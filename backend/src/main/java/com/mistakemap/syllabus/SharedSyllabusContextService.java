package com.mistakemap.syllabus;

import com.mistakemap.geniffy.GeniffyClient;
import com.mistakemap.geniffy.GeniffyDtos;
import com.mistakemap.geniffy.GeniffyException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Optional read-only shared curriculum context recalled from the deterministic
 * shared Geniffy space. No student identity or student-private data is accepted
 * or sent, and no shared-space write or delete operation is exposed.
 */
@Service
public class SharedSyllabusContextService {

    static final String SHARED_BRIEFING_CUE =
            "Recall shared public MistakeMap syllabus objectives for adaptive practice.";
    static final String BRIEFING_PROJECT = "mistakemap";
    static final int BRIEFING_BUDGET_CHARS = 2000;
    static final int MAX_RETURNED_MEMORIES = 10;

    private static final Set<String> GENERIC_TOKENS = Set.of(
            "the", "and", "are", "but", "for", "from", "into", "not", "that", "their",
            "them", "then", "there", "these", "they", "this", "those", "was", "were",
            "with", "would", "could", "should", "have", "has", "had", "will", "can",
            "may", "might", "must", "only", "just", "very", "like", "using", "use",
            "used", "about", "after", "before", "between", "during", "every", "each",
            "more", "most", "some", "many", "such", "than", "when", "where", "which",
            "while", "also", "shared", "syllabus", "objective", "objectives",
            "curriculum", "catalog", "public", "mistakemap", "practice", "adaptive",
            "recall", "memory", "context", "student", "students", "question",
            "questions", "exam", "topic", "subtopic", "focus", "priority", "review"
    );

    private static final Logger logger =
            LoggerFactory.getLogger(SharedSyllabusContextService.class);

    private final GeniffyClient geniffyClient;
    private final SharedSyllabusSpaceResolver spaceResolver;
    private final SharedSyllabusObjectiveCatalog objectiveCatalog;

    public SharedSyllabusContextService(
            GeniffyClient geniffyClient,
            SharedSyllabusSpaceResolver spaceResolver,
            SharedSyllabusObjectiveCatalog objectiveCatalog
    ) {
        this.geniffyClient = geniffyClient;
        this.spaceResolver = spaceResolver;
        this.objectiveCatalog = objectiveCatalog;
    }

    public SharedSyllabusContext recall() {
        try {
            List<SharedSyllabusObjective> localObjectives =
                    objectiveCatalog.loadObjectives();
            if (localObjectives.isEmpty()) {
                return SharedSyllabusContext.empty();
            }

            GeniffyDtos.BriefingResponse response = geniffyClient.briefing(
                    spaceResolver.resolve(),
                    new GeniffyDtos.BriefingRequest(
                            SHARED_BRIEFING_CUE,
                            BRIEFING_PROJECT,
                            BRIEFING_BUDGET_CHARS
                    )
            );
            if (response == null || response.memories() == null) {
                return SharedSyllabusContext.empty();
            }

            List<String> memoryTexts = response.memories().stream()
                    .filter(memory -> memory != null)
                    .map(GeniffyDtos.GeniffyMemory::text)
                    .filter(text -> text != null && !text.isBlank())
                    .limit(MAX_RETURNED_MEMORIES)
                    .toList();
            if (memoryTexts.isEmpty()) {
                return SharedSyllabusContext.empty();
            }

            List<SharedSyllabusObjective> matchedObjectives = localObjectives.stream()
                    .filter(objective -> memoryTexts.stream()
                            .anyMatch(text -> matches(text, objective)))
                    .toList();
            if (matchedObjectives.isEmpty()) {
                return SharedSyllabusContext.empty();
            }
            return new SharedSyllabusContext(matchedObjectives);
        } catch (GeniffyException exception) {
            logger.warn(
                    "Shared syllabus recall failed with status {}",
                    exception.getStatusCode()
            );
            return SharedSyllabusContext.empty();
        } catch (RuntimeException exception) {
            logger.warn(
                    "Shared syllabus recall unavailable ({})",
                    exception.getClass().getSimpleName()
            );
            return SharedSyllabusContext.empty();
        }
    }

    private boolean matches(String text, SharedSyllabusObjective objective) {
        if (text == null || text.isBlank() || objective == null) {
            return false;
        }
        String lowerText = text.toLowerCase(Locale.ROOT);
        String normalizedText = normalizePhrase(text);

        String lowerKey = objective.key().toLowerCase(Locale.ROOT);
        if (!lowerKey.isBlank() && lowerText.contains(lowerKey)) {
            return true;
        }
        if (!lowerKey.isBlank()) {
            String keyPhrase = normalizePhrase(lowerKey.replace('.', ' '));
            if (!keyPhrase.isEmpty() && normalizedText.contains(keyPhrase)) {
                return true;
            }
        }
        for (String misconceptionKey : objective.misconceptionKeys()) {
            String lowerMisconceptionKey = misconceptionKey.toLowerCase(Locale.ROOT);
            if (!lowerMisconceptionKey.isBlank()
                    && lowerText.contains(lowerMisconceptionKey)) {
                return true;
            }
        }

        String topic = normalizePhrase(objective.topic());
        String subtopic = normalizePhrase(objective.subtopic());
        if (!topic.isEmpty() && !subtopic.isEmpty()
                && normalizedText.contains(topic + " " + subtopic)) {
            return true;
        }

        Set<String> memoryTokens = tokens(text);
        if (memoryTokens.isEmpty()) {
            return false;
        }
        Set<String> objectiveTokens = new HashSet<>();
        objectiveTokens.addAll(tokens(objective.topic()));
        objectiveTokens.addAll(tokens(objective.subtopic()));
        for (String misconceptionKey : objective.misconceptionKeys()) {
            objectiveTokens.addAll(tokens(misconceptionKey));
        }
        objectiveTokens.retainAll(memoryTokens);
        return objectiveTokens.size() >= 2;
    }

    private Set<String> tokens(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String raw : value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (raw.length() < 3 || GENERIC_TOKENS.contains(raw)) {
                continue;
            }
            String token = raw.length() > 4 && raw.endsWith("s")
                    && !raw.endsWith("ss")
                    ? raw.substring(0, raw.length() - 1)
                    : raw;
            if (token.length() >= 3 && !GENERIC_TOKENS.contains(token)) {
                result.add(token);
            }
        }
        return result;
    }

    private String normalizePhrase(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip()
                .replaceAll("\\s+", " ");
    }
}
