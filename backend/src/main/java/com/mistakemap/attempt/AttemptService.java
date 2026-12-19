package com.mistakemap.attempt;

import com.mistakemap.auth.AppUser;
import com.mistakemap.auth.AppUserRepository;
import com.mistakemap.catalog.MisconceptionCatalogRepository;
import com.mistakemap.catalog.Question;
import com.mistakemap.catalog.QuestionRepository;
import com.mistakemap.geniffy.GeniffyMemoryService;
import com.mistakemap.web.ApiException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AttemptService {

    private final AttemptRepository attemptRepository;
    private final StudentMisconceptionRepository misconceptionRepository;
    private final MasteryEventRepository masteryEventRepository;
    private final QuestionRepository questionRepository;
    private final MisconceptionCatalogRepository catalogRepository;
    private final AppUserRepository userRepository;
    private final AnswerGrader answerGrader;
    private final MisconceptionAnalyzer misconceptionAnalyzer;
    private final GeniffyMemoryService geniffyMemoryService;
    private final MasteryService masteryService;

    public AttemptService(
            AttemptRepository attemptRepository,
            StudentMisconceptionRepository misconceptionRepository,
            MasteryEventRepository masteryEventRepository,
            QuestionRepository questionRepository,
            MisconceptionCatalogRepository catalogRepository,
            AppUserRepository userRepository,
            AnswerGrader answerGrader,
            MisconceptionAnalyzer misconceptionAnalyzer,
            GeniffyMemoryService geniffyMemoryService,
            MasteryService masteryService
    ) {
        this.attemptRepository = attemptRepository;
        this.misconceptionRepository = misconceptionRepository;
        this.masteryEventRepository = masteryEventRepository;
        this.questionRepository = questionRepository;
        this.catalogRepository = catalogRepository;
        this.userRepository = userRepository;
        this.answerGrader = answerGrader;
        this.misconceptionAnalyzer = misconceptionAnalyzer;
        this.geniffyMemoryService = geniffyMemoryService;
        this.masteryService = masteryService;
    }

    @Transactional
    public SubmissionResult submit(
            AppUser currentStudent,
            SubmitAttemptRequest request,
            String idempotencyKeyHeader
    ) {
        String idempotencyKey = resolveIdempotencyKey(idempotencyKeyHeader);
        AppUser student = lockCurrentStudent(currentStudent);

        var existing = attemptRepository.findByStudentIdAndIdempotencyKey(
                student.getId(),
                idempotencyKey
        );
        if (existing.isPresent()) {
            Attempt attempt = existing.get();
            if (!matchesRequest(attempt, request)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Idempotency-Key was already used with a different attempt"
                );
            }
            return new SubmissionResult(toResponse(attempt), false);
        }

        Question question = questionRepository.findById(request.questionId())
                .filter(Question::isActive)
                .filter(candidate -> isEligibleForStudent(candidate, student))
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Question not found"
                ));

        String submittedAnswer = request.answer().strip();
        String reasoning = request.reasoning().strip();
        boolean correct = answerGrader.isCorrect(
                question.getCorrectAnswer(),
                submittedAnswer
        );
        Instant now = Instant.now();

        Attempt attempt = new Attempt(
                student,
                question,
                submittedAnswer,
                reasoning,
                request.confidence(),
                request.timeTakenSeconds(),
                correct,
                now,
                idempotencyKey
        );
        attemptRepository.saveAndFlush(attempt);

        if (correct) {
            masteryService.recordQualifyingAttempt(attempt);
        } else {
            misconceptionAnalyzer.analyze(question, submittedAnswer, false)
                    .ifPresent(proposedKey -> createProposal(attempt, proposedKey, now));
        }

        return new SubmissionResult(toResponse(attempt), true);
    }

    @Transactional(readOnly = true)
    public AttemptResponse getAttempt(AppUser currentStudent, Long attemptId) {
        Attempt attempt = findOwnedAttempt(currentStudent, attemptId);
        return toResponse(attempt);
    }

    @Transactional
    public AttemptResponse confirmAnalysis(
            AppUser currentStudent,
            Long attemptId,
            ConfirmAnalysisRequest request
    ) {
        lockCurrentStudent(currentStudent);
        Attempt attempt = findOwnedAttempt(currentStudent, attemptId);
        StudentMisconception misconception = misconceptionRepository
                .findByAttemptId(attemptId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "No misconception analysis to confirm for this attempt"
                ));

        String confirmedKey = request.confirmedMisconceptionKey().strip();
        if (!catalogRepository.existsById(confirmedKey)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Unknown misconception key"
            );
        }

        if (misconception.getConfirmationState() == ConfirmationState.CONFIRMED) {
            if (confirmedKey.equals(misconception.getConfirmedMisconceptionKey())) {
                geniffyMemoryService.registerPendingWrite(misconception.getId());
                scheduleConfirmedMemoryWrite(misconception.getId());
                return toResponse(attempt);
            }
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Misconception analysis was already confirmed"
            );
        }

        Instant confirmedAt = Instant.now();
        misconception.confirm(confirmedKey, confirmedAt);
        masteryEventRepository.save(new MasteryEvent(
                attempt.getStudent(),
                attempt,
                confirmedKey,
                MasteryEvent.CONFIRMED,
                confirmedAt
        ));
        geniffyMemoryService.registerPendingWrite(misconception.getId());
        scheduleConfirmedMemoryWrite(misconception.getId());

        return toResponse(attempt);
    }

    private void scheduleConfirmedMemoryWrite(Long misconceptionId) {
        if (misconceptionId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            geniffyMemoryService.saveConfirmedMisconception(misconceptionId);
                        }
                    }
            );
            return;
        }
        geniffyMemoryService.saveConfirmedMisconception(misconceptionId);
    }

    private boolean isEligibleForStudent(Question question, AppUser student) {
        if (question.getTargetStudentId() != null
                && !Objects.equals(question.getTargetStudentId(), student.getId())) {
            return false;
        }
        if (question.getCourseId() != null) {
            return student.getCourseId() != null
                    && Objects.equals(question.getCourseId(), student.getCourseId());
        }
        return true;
    }

    private void createProposal(Attempt attempt, String proposedKey, Instant proposedAt) {
        if (!catalogRepository.existsById(proposedKey)) {
            throw new IllegalStateException(
                    "Misconception analyzer returned an unknown key: " + proposedKey
            );
        }
        misconceptionRepository.save(new StudentMisconception(
                attempt,
                proposedKey,
                proposedAt
        ));
    }

    private AppUser lockCurrentStudent(AppUser currentStudent) {
        return userRepository.findByIdForUpdate(currentStudent.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Demo login required"
                ));
    }

    private Attempt findOwnedAttempt(AppUser currentStudent, Long attemptId) {
        Attempt attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Attempt not found"
                ));
        if (!attempt.getStudent().getId().equals(currentStudent.getId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "You do not have access to this attempt"
            );
        }
        return attempt;
    }

    private boolean matchesRequest(Attempt attempt, SubmitAttemptRequest request) {
        return Objects.equals(attempt.getQuestion().getId(), request.questionId())
                && Objects.equals(attempt.getSubmittedAnswer(), request.answer().strip())
                && Objects.equals(attempt.getReasoning(), request.reasoning().strip())
                && Objects.equals(attempt.getConfidence(), request.confidence())
                && Objects.equals(attempt.getTimeTakenSeconds(), request.timeTakenSeconds());
    }

    private String resolveIdempotencyKey(String headerValue) {
        if (headerValue == null) {
            return UUID.randomUUID().toString();
        }
        String key = headerValue.strip();
        if (key.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must not be blank"
            );
        }
        if (key.length() > 100) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be at most 100 characters"
            );
        }
        return key;
    }

    private AttemptResponse toResponse(Attempt attempt) {
        MisconceptionAnalysisResponse analysis = misconceptionRepository
                .findByAttemptId(attempt.getId())
                .map(this::toAnalysisResponse)
                .orElse(null);

        return new AttemptResponse(
                attempt.getId(),
                attempt.getQuestion().getId(),
                attempt.getSubmittedAnswer(),
                attempt.getReasoning(),
                attempt.getConfidence(),
                attempt.getTimeTakenSeconds(),
                attempt.isCorrect(),
                attempt.getSubmittedAt(),
                attempt.getIdempotencyKey(),
                analysis
        );
    }

    private MisconceptionAnalysisResponse toAnalysisResponse(
            StudentMisconception misconception
    ) {
        String confirmedKey = misconception.getConfirmedMisconceptionKey();
        MasteryService.MasterySnapshot mastery = confirmedKey == null
                ? new MasteryService.MasterySnapshot(null, 0, null)
                : masteryService.getSnapshot(
                        misconception.getAttempt().getStudent().getId(),
                        confirmedKey
                );
        return new MisconceptionAnalysisResponse(
                misconception.getConfirmationState().name(),
                misconceptionView(misconception.getProposedMisconceptionKey()),
                confirmedKey == null ? null : misconceptionView(confirmedKey),
                confirmedKey != null
                        && !confirmedKey.equals(misconception.getProposedMisconceptionKey()),
                misconception.getProposedAt(),
                misconception.getConfirmedAt(),
                mastery.status(),
                mastery.qualifyingAttemptCount(),
                mastery.masteredAt()
        );
    }

    private MisconceptionView misconceptionView(String key) {
        return catalogRepository.findById(key)
                .map(MisconceptionView::from)
                .orElseThrow(() -> new IllegalStateException(
                        "Misconception catalog key not found: " + key
                ));
    }

    public record SubmissionResult(AttemptResponse response, boolean created) {
    }
}
