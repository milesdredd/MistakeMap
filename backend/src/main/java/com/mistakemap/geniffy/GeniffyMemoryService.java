package com.mistakemap.geniffy;

import com.mistakemap.attempt.Attempt;
import com.mistakemap.attempt.ConfirmationState;
import com.mistakemap.attempt.StudentMisconception;
import com.mistakemap.attempt.StudentMisconceptionRepository;
import com.mistakemap.auth.AppUser;
import com.mistakemap.catalog.MisconceptionCatalog;
import com.mistakemap.catalog.MisconceptionCatalogRepository;
import com.mistakemap.catalog.Question;
import com.mistakemap.web.ApiException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GeniffyMemoryService {

    static final String BRIEFING_CUE =
            "Recall this student's confirmed misconceptions for the next tutoring session.";
    static final String BRIEFING_PROJECT = "mistakemap";
    static final int BRIEFING_BUDGET_CHARS = 2000;
    static final int MAX_RETURNED_MEMORIES = 10;
    static final int MAX_SYNC_ATTEMPTS = 5;

    private static final Logger logger = LoggerFactory.getLogger(GeniffyMemoryService.class);

    private final GeniffyClient geniffyClient;
    private final GeniffySpaceResolver spaceResolver;
    private final StudentMisconceptionRepository misconceptionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
    private final GeniffyMemorySyncRepository syncRepository;

    public GeniffyMemoryService(
            GeniffyClient geniffyClient,
            GeniffySpaceResolver spaceResolver,
            StudentMisconceptionRepository misconceptionRepository,
            MisconceptionCatalogRepository catalogRepository,
            GeniffyMemorySyncRepository syncRepository
    ) {
        this.geniffyClient = geniffyClient;
        this.spaceResolver = spaceResolver;
        this.misconceptionRepository = misconceptionRepository;
        this.catalogRepository = catalogRepository;
        this.syncRepository = syncRepository;
    }

    public void registerPendingWrite(Long misconceptionId) {
        if (misconceptionId == null) {
            return;
        }
        if (syncRepository.findById(misconceptionId).isPresent()) {
            return;
        }
        syncRepository.save(new GeniffyMemorySync(misconceptionId, Instant.now()));
    }

    /**
     * Reopens an already synced misconception so a corrected confirmation is written again.
     */
    public void resetPendingWrite(Long misconceptionId) {
        if (misconceptionId == null) {
            return;
        }
        GeniffyMemorySync sync = syncRepository.findById(misconceptionId)
                .orElse(null);
        if (sync == null) {
            syncRepository.save(new GeniffyMemorySync(misconceptionId, Instant.now()));
            return;
        }
        sync.reopenForRewrite(Instant.now());
        syncRepository.save(sync);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveConfirmedMisconception(Long misconceptionId) {
        if (misconceptionId == null) {
            return;
        }

        GeniffyMemorySync sync = syncRepository
                .findByIdForUpdate(misconceptionId)
                .orElse(null);
        if (sync == null || sync.getStatus() == GeniffyMemorySyncStatus.SYNCED) {
            return;
        }
        if (sync.getAttemptCount() >= MAX_SYNC_ATTEMPTS) {
            if (sync.getStatus() != GeniffyMemorySyncStatus.FAILED) {
                sync.markInvalidLocalState(Instant.now(), "ATTEMPTS_EXHAUSTED");
                syncRepository.save(sync);
            }
            return;
        }

        StudentMisconception misconception = misconceptionRepository
                .findDetailedById(misconceptionId)
                .orElse(null);
        if (misconception == null
                || misconception.getConfirmationState() != ConfirmationState.CONFIRMED) {
            sync.markInvalidLocalState(Instant.now(), "INVALID_LOCAL_STATE");
            syncRepository.save(sync);
            return;
        }

        String confirmedKey = misconception.getConfirmedMisconceptionKey();
        Instant confirmedAt = misconception.getConfirmedAt();
        Attempt attempt = misconception.getAttempt();
        if (confirmedKey == null
                || confirmedKey.isBlank()
                || confirmedAt == null
                || attempt == null
                || attempt.isCorrect()
                || attempt.getQuestion() == null) {
            sync.markInvalidLocalState(Instant.now(), "INVALID_LOCAL_STATE");
            syncRepository.save(sync);
            return;
        }

        MisconceptionCatalog catalog = catalogRepository.findById(confirmedKey).orElse(null);
        if (catalog == null) {
            sync.markInvalidLocalState(Instant.now(), "INVALID_LOCAL_STATE");
            syncRepository.save(sync);
            return;
        }

        String space;
        GeniffyDtos.AddMemoryRequest request;
        try {
            space = spaceResolver.resolve(attempt.getStudent().getId());
            request = buildAddMemoryRequest(
                    misconception,
                    attempt,
                    catalog,
                    confirmedKey,
                    confirmedAt
            );
        } catch (RuntimeException exception) {
            sync.markInvalidLocalState(Instant.now(), "INVALID_LOCAL_STATE");
            syncRepository.save(sync);
            logger.warn(
                    "Confirmed misconception memory {} has invalid local sync data ({})",
                    misconceptionId,
                    exception.getClass().getSimpleName()
            );
            return;
        }

        sync.recordAttemptStarted(Instant.now());
        try {
            geniffyClient.addMemory(space, request);
            sync.recordSuccess(Instant.now());
            logger.info(
                    "Confirmed misconception memory {} synced on attempt {}",
                    misconceptionId,
                    sync.getAttemptCount()
            );
        } catch (GeniffyException exception) {
            int statusCode = exception.getStatusCode();
            sync.recordFailure(Instant.now(), "HTTP_" + statusCode, MAX_SYNC_ATTEMPTS);
            logger.warn(
                    "Geniffy rejected confirmed misconception memory {} on attempt {} with status {} ({})",
                    misconceptionId,
                    sync.getAttemptCount(),
                    statusCode,
                    sync.getStatus()
            );
        } catch (RuntimeException exception) {
            sync.recordFailure(Instant.now(), "PROVIDER_UNAVAILABLE", MAX_SYNC_ATTEMPTS);
            logger.warn(
                    "Geniffy memory write unavailable for confirmed misconception {} on attempt {} ({}, {})",
                    misconceptionId,
                    sync.getAttemptCount(),
                    exception.getClass().getSimpleName(),
                    sync.getStatus()
            );
        }
        syncRepository.save(sync);
    }

    public MemoryBriefingResponse recall(AppUser student) {
        try {
            String space = spaceResolver.resolve(student);
            GeniffyDtos.BriefingResponse response = geniffyClient.briefing(
                    space,
                    new GeniffyDtos.BriefingRequest(
                            BRIEFING_CUE,
                            BRIEFING_PROJECT,
                            BRIEFING_BUDGET_CHARS
                    )
            );

            if (response == null) {
                return new MemoryBriefingResponse("", List.of());
            }

            List<MemorySummary> memories = response.memories() == null
                    ? List.of()
                    : response.memories().stream()
                            .filter(Objects::nonNull)
                            .filter(memory ->
                                    memory.text() != null && !memory.text().isBlank())
                            .limit(MAX_RETURNED_MEMORIES)
                            .map(memory -> new MemorySummary(
                                    memory.text(),
                                    memory.kind(),
                                    memory.status()
                            ))
                            .toList();

            return new MemoryBriefingResponse(
                    response.briefing() == null ? "" : response.briefing(),
                    memories
            );
        } catch (GeniffyException exception) {
            logger.warn("Geniffy recall failed with status {}", exception.getStatusCode());
            throw unavailable();
        } catch (RuntimeException exception) {
            logger.warn(
                    "Geniffy recall unavailable ({})",
                    exception.getClass().getSimpleName()
            );
            throw unavailable();
        }
    }

    private GeniffyDtos.AddMemoryRequest buildAddMemoryRequest(
            StudentMisconception misconception,
            Attempt attempt,
            MisconceptionCatalog catalog,
            String confirmedKey,
            Instant confirmedAt
    ) {
        Question question = attempt.getQuestion();
        String text = "Confirmed misconception " + confirmedKey
                + " (" + catalog.getLabel() + "): " + catalog.getDescription()
                + " Question " + question.getExternalKey()
                + " [" + question.getExam() + " / " + question.getTopic()
                + " / " + question.getSubtopic() + "]: " + question.getPrompt();
        String title = "Confirmed misconception: " + catalog.getLabel();
        String saidAt = confirmedAt.atZone(ZoneOffset.UTC).toLocalDate().toString();
        String externalId = "confirmed-misconception-" + misconception.getId();

        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("kind", "confirmed_misconception");
        labels.put("misconception", confirmedKey);
        labels.put("exam", question.getExam());
        labels.put("topic", question.getTopic());
        labels.put("question", question.getExternalKey());

        return new GeniffyDtos.AddMemoryRequest(
                text,
                title,
                saidAt,
                externalId,
                Collections.unmodifiableMap(labels)
        );
    }

    private ApiException unavailable() {
        return new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Memory recall is currently unavailable"
        );
    }
}
