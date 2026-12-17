package com.mistakemap.catalog;

import com.mistakemap.syllabus.SharedSyllabusContext;
import com.mistakemap.syllabus.SharedSyllabusObjective;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic ranking of eligible catalog questions from confirmed misconception
 * signals and recalled Geniffy memory text.
 */
public final class AdaptiveQuestionRanker {

    private static final Set<String> GENERIC_TOKENS = Set.of(
            "about", "added", "adding", "adds", "after", "again", "against", "also",
            "answer", "answers", "because", "before", "being", "between", "both",
            "cannot", "confirmed", "correct", "correctly", "could", "directly", "does",
            "doing", "done", "each", "error", "errors", "every", "from", "have",
            "having", "incorrect", "incorrectly", "into", "just", "less", "like",
            "made", "make", "many", "might", "misconception", "misconceptions", "more",
            "most", "much", "must", "only", "other", "over", "question", "questions",
            "same", "should", "some", "student", "students", "such", "than", "that",
            "their", "them", "then", "there", "these", "they", "this", "those",
            "through", "under", "using", "very", "want", "were", "what", "when",
            "where", "which", "while", "with", "would", "wrong", "your"
    );

    private AdaptiveQuestionRanker() {
    }

    public record MisconceptionSignal(
            String key,
            String label,
            String description,
            Set<String> topics,
            Set<String> subtopics
    ) {
        public MisconceptionSignal {
            key = key == null ? "" : key;
            label = label == null ? "" : label;
            description = description == null ? "" : description;
            topics = topics == null ? Set.of() : Set.copyOf(topics);
            subtopics = subtopics == null ? Set.of() : Set.copyOf(subtopics);
        }
    }

    public record QuestionCandidate(
            Long id,
            String exam,
            String topic,
            String subtopic,
            String primaryMisconceptionKey,
            Set<String> targetMisconceptionKeys
    ) {
        public QuestionCandidate(
                Long id,
                String topic,
                String subtopic,
                String primaryMisconceptionKey,
                Set<String> targetMisconceptionKeys
        ) {
            this(id, "", topic, subtopic, primaryMisconceptionKey, targetMisconceptionKeys);
        }

        public QuestionCandidate {
            exam = exam == null ? "" : exam;
            topic = topic == null ? "" : topic;
            subtopic = subtopic == null ? "" : subtopic;
            primaryMisconceptionKey =
                    primaryMisconceptionKey == null ? "" : primaryMisconceptionKey;
            targetMisconceptionKeys = targetMisconceptionKeys == null
                    ? Set.of()
                    : Set.copyOf(targetMisconceptionKeys);
        }

        boolean targets(String key) {
            return primaryMisconceptionKey.equals(key)
                    || targetMisconceptionKeys.contains(key);
        }
    }

    public static List<QuestionCandidate> rank(
            List<QuestionCandidate> candidates,
            List<MisconceptionSignal> confirmedSignals,
            List<String> memoryTexts
    ) {
        return rank(
                candidates,
                confirmedSignals,
                memoryTexts,
                SharedSyllabusContext.empty()
        );
    }

    public static List<QuestionCandidate> rank(
            List<QuestionCandidate> candidates,
            List<MisconceptionSignal> confirmedSignals,
            List<String> memoryTexts,
            SharedSyllabusContext sharedContext
    ) {
        List<QuestionCandidate> uniqueCandidates = deduplicate(candidates);
        if (uniqueCandidates.isEmpty()) {
            return List.of();
        }

        Set<String> matchedKeys = matchingConfirmedKeys(confirmedSignals, memoryTexts);
        List<SharedSyllabusObjective> sharedObjectives =
                sharedContext == null ? List.of() : sharedContext.objectives();
        if (matchedKeys.isEmpty() && sharedObjectives.isEmpty()) {
            return uniqueCandidates.stream()
                    .sorted(Comparator.comparing(
                            QuestionCandidate::id,
                            Comparator.nullsLast(Long::compareTo)
                    ))
                    .toList();
        }

        Set<String> preferredTopics = new HashSet<>();
        Set<String> preferredSubtopics = new HashSet<>();
        if (!matchedKeys.isEmpty()) {
            for (MisconceptionSignal signal : confirmedSignals) {
                if (signal == null || !matchedKeys.contains(signal.key())) {
                    continue;
                }
                for (String topic : signal.topics()) {
                    String normalized = normalizePhrase(topic);
                    if (!normalized.isEmpty()) {
                        preferredTopics.add(normalized);
                    }
                }
                for (String subtopic : signal.subtopics()) {
                    String normalized = normalizePhrase(subtopic);
                    if (!normalized.isEmpty()) {
                        preferredSubtopics.add(normalized);
                    }
                }
            }
        }

        return uniqueCandidates.stream()
                .sorted(Comparator
                        .comparingInt((QuestionCandidate question) -> score(
                                question,
                                matchedKeys,
                                preferredTopics,
                                preferredSubtopics,
                                sharedObjectives
                        ))
                        .reversed()
                        .thenComparing(
                                QuestionCandidate::id,
                                Comparator.nullsLast(Long::compareTo)
                        ))
                .toList();
    }

    private static List<QuestionCandidate> deduplicate(List<QuestionCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Map<Long, QuestionCandidate> byId = new LinkedHashMap<>();
        for (QuestionCandidate candidate : candidates) {
            if (candidate != null && candidate.id() != null) {
                byId.putIfAbsent(candidate.id(), candidate);
            }
        }
        return new ArrayList<>(byId.values());
    }

    private static Set<String> matchingConfirmedKeys(
            List<MisconceptionSignal> confirmedSignals,
            List<String> memoryTexts
    ) {
        if (confirmedSignals == null
                || confirmedSignals.isEmpty()
                || memoryTexts == null
                || memoryTexts.isEmpty()) {
            return Set.of();
        }
        List<String> usableTexts = memoryTexts.stream()
                .filter(text -> text != null && !text.isBlank())
                .toList();
        if (usableTexts.isEmpty()) {
            return Set.of();
        }

        Set<String> matched = new LinkedHashSet<>();
        for (MisconceptionSignal signal : confirmedSignals) {
            if (signal == null || signal.key().isBlank()) {
                continue;
            }
            if (usableTexts.stream().anyMatch(text -> matches(text, signal))) {
                matched.add(signal.key());
            }
        }
        return matched;
    }

    private static boolean matches(String text, MisconceptionSignal signal) {
        String lowerText = text.toLowerCase(Locale.ROOT);
        String lowerKey = signal.key().toLowerCase(Locale.ROOT).strip();
        if (!lowerKey.isEmpty() && lowerText.contains(lowerKey)) {
            return true;
        }

        String normalizedText = normalizePhrase(text);
        String normalizedLabel = normalizePhrase(signal.label());
        if (normalizedLabel.length() >= 4 && normalizedText.contains(normalizedLabel)) {
            return true;
        }

        Set<String> memoryTokens = tokens(text);
        if (memoryTokens.isEmpty()) {
            return false;
        }

        Set<String> keyLabelTokens = new HashSet<>();
        keyLabelTokens.addAll(tokens(signal.key()));
        keyLabelTokens.addAll(tokens(signal.label()));
        if (!intersection(memoryTokens, keyLabelTokens).isEmpty()) {
            return true;
        }

        Set<String> descriptionTokens = new HashSet<>(tokens(signal.description()));
        for (String topic : signal.topics()) {
            descriptionTokens.addAll(tokens(topic));
        }
        for (String subtopic : signal.subtopics()) {
            descriptionTokens.addAll(tokens(subtopic));
        }
        if (intersection(memoryTokens, descriptionTokens).size() >= 2) {
            return true;
        }

        for (String topic : signal.topics()) {
            String phrase = normalizePhrase(topic);
            if (phrase.length() >= 4 && normalizedText.contains(phrase)) {
                return true;
            }
        }
        for (String subtopic : signal.subtopics()) {
            String phrase = normalizePhrase(subtopic);
            if (phrase.length() >= 4 && normalizedText.contains(phrase)) {
                return true;
            }
        }
        return false;
    }

    private static int score(
            QuestionCandidate question,
            Set<String> matchedKeys,
            Set<String> preferredTopics,
            Set<String> preferredSubtopics,
            List<SharedSyllabusObjective> sharedObjectives
    ) {
        if ((!question.primaryMisconceptionKey().isBlank()
                && matchedKeys.contains(question.primaryMisconceptionKey()))
                || question.targetMisconceptionKeys().stream().anyMatch(matchedKeys::contains)) {
            return 4;
        }
        String topic = normalizePhrase(question.topic());
        String subtopic = normalizePhrase(question.subtopic());
        if ((!topic.isEmpty() && preferredTopics.contains(topic))
                || (!subtopic.isEmpty() && preferredSubtopics.contains(subtopic))) {
            return 2;
        }
        if (matchesSharedObjective(question, sharedObjectives)) {
            return 1;
        }
        return 0;
    }

    private static boolean matchesSharedObjective(
            QuestionCandidate question,
            List<SharedSyllabusObjective> sharedObjectives
    ) {
        if (sharedObjectives == null || sharedObjectives.isEmpty()) {
            return false;
        }
        String questionExam = normalizePhrase(question.exam());
        String questionTopic = normalizePhrase(question.topic());
        String questionSubtopic = normalizePhrase(question.subtopic());
        for (SharedSyllabusObjective objective : sharedObjectives) {
            if (objective == null) {
                continue;
            }
            String objectiveExam = normalizePhrase(objective.exam());
            String objectiveTopic = normalizePhrase(objective.topic());
            String objectiveSubtopic = normalizePhrase(objective.subtopic());
            boolean examMatches = questionExam.isEmpty()
                    || objectiveExam.isEmpty()
                    || questionExam.equals(objectiveExam);
            if (examMatches
                    && !questionTopic.isEmpty()
                    && questionTopic.equals(objectiveTopic)
                    && !questionSubtopic.isEmpty()
                    && questionSubtopic.equals(objectiveSubtopic)) {
                return true;
            }
            if (objective.misconceptionKeys().contains(question.primaryMisconceptionKey())
                    || question.targetMisconceptionKeys().stream()
                            .anyMatch(objective.misconceptionKeys()::contains)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> intersection(Set<String> left, Set<String> right) {
        Set<String> result = new HashSet<>(left);
        result.retainAll(right);
        return result;
    }

    private static Set<String> tokens(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String raw : value.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (raw.length() < 3 || GENERIC_TOKENS.contains(raw)) {
                continue;
            }
            String token = singularize(raw);
            if (token.length() >= 3 && !GENERIC_TOKENS.contains(token)) {
                result.add(token);
            }
        }
        return result;
    }

    private static String singularize(String token) {
        if (token.length() > 4 && token.endsWith("s") && !token.endsWith("ss")) {
            return token.substring(0, token.length() - 1);
        }
        return token;
    }

    private static String normalizePhrase(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .strip()
                .replaceAll("\\s+", " ");
    }
}
