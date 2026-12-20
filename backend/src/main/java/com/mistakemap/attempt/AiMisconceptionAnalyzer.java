package com.mistakemap.attempt;

import com.mistakemap.ai.AiClient;
import com.mistakemap.catalog.MisconceptionCatalog;
import com.mistakemap.catalog.MisconceptionCatalogRepository;
import com.mistakemap.catalog.Question;
import com.mistakemap.catalog.TopicWeaknessCatalog;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Uses the configured AI model to work out which weakness topic an incorrect answer exposes.
 * Falls back to the question's catalogued primary misconception when AI is unavailable or
 * returns an unusable response.
 */
@Primary
@Component
public class AiMisconceptionAnalyzer implements MisconceptionAnalyzer {

    private static final Logger logger = LoggerFactory.getLogger(AiMisconceptionAnalyzer.class);

    private static final String SYSTEM_PROMPT = """
            You are an expert tutor analyzing why a student could not solve an exam question.
            Identify the weakness topic (the concept or skill the student is unable to solve), not just the answer mistake.
            Prefer an existing catalog key when it accurately describes the weakness.
            Otherwise create a new concise weakness topic key beginning with "ai." (lowercase letters, digits, dots, underscores).
            Always return a single valid JSON object with fields "key", "label", and "description".
            No markdown, no code fences, no extra text.
            """;

    private final AiClient aiClient;
    private final MisconceptionCatalogRepository catalogRepository;
    private final DeterministicMisconceptionAnalyzer deterministicAnalyzer;
    private final TopicWeaknessCatalog topicWeaknessCatalog;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiMisconceptionAnalyzer(
            AiClient aiClient,
            MisconceptionCatalogRepository catalogRepository,
            DeterministicMisconceptionAnalyzer deterministicAnalyzer,
            TopicWeaknessCatalog topicWeaknessCatalog
    ) {
        this.aiClient = aiClient;
        this.catalogRepository = catalogRepository;
        this.deterministicAnalyzer = deterministicAnalyzer;
        this.topicWeaknessCatalog = topicWeaknessCatalog;
    }

    @Override
    public Optional<String> analyze(
            Question question,
            String submittedAnswer,
            String reasoning,
            boolean correct
    ) {
        if (correct) {
            return Optional.empty();
        }
        Optional<String> fallback = deterministicAnalyzer.analyze(
                question,
                submittedAnswer,
                reasoning,
                false
        ).filter(key -> !TopicWeaknessCatalog.LEGACY_UNCLASSIFIED_KEY.equals(key));
        if (!aiClient.isConfigured()) {
            return fallback.isPresent() ? fallback : topicFallback(question);
        }
        try {
            String rawResponse = aiClient.chat(
                    SYSTEM_PROMPT,
                    buildUserPrompt(question, submittedAnswer, reasoning)
            );
            Optional<String> aiKey = parseAndStore(rawResponse, question);
            if (aiKey.isPresent()) {
                return aiKey;
            }
            logger.warn(
                    "AI misconception analysis for question {} returned no usable topic key; using fallback",
                    question.getExternalKey()
            );
        } catch (RuntimeException exception) {
            logger.warn(
                    "AI misconception analysis failed for question {} ({}); using fallback",
                    question.getExternalKey(),
                    exception.getClass().getSimpleName()
            );
        }
        return fallback.isPresent() ? fallback : topicFallback(question);
    }

    private Optional<String> topicFallback(Question question) {
        MisconceptionCatalog weakness = topicWeaknessCatalog.ensureForTopic(
                question.getTopic(),
                question.getSubtopic(),
                question.getExam()
        );
        return Optional.of(weakness.getKey());
    }

    private String buildUserPrompt(
            Question question,
            String submittedAnswer,
            String reasoning
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append("Exam: ").append(question.getExam())
                .append(" | Topic: ").append(question.getTopic())
                .append(" | Subtopic: ").append(question.getSubtopic())
                .append(" | Difficulty: ").append(question.getDifficulty()).append("\n");
        builder.append("Question: ").append(question.getPrompt()).append("\n");
        List<String> options = question.getOptions();
        if (!options.isEmpty()) {
            builder.append("Options:\n");
            for (int index = 0; index < options.size(); index++) {
                builder.append((char) ('A' + index)).append(") ")
                        .append(options.get(index)).append("\n");
            }
        }
        builder.append("Correct answer: ").append(question.getCorrectAnswer()).append("\n");
        builder.append("Explanation: ").append(question.getExplanation()).append("\n");
        builder.append("Student answer: ").append(submittedAnswer).append("\n");
        builder.append("Student reasoning: ")
                .append(reasoning == null || reasoning.isBlank() ? "(not provided)" : reasoning)
                .append("\n\n");
        builder.append("Weakness topic catalog:\n");
        for (MisconceptionCatalog entry : catalogRepository.findAll()) {
            if (TopicWeaknessCatalog.LEGACY_UNCLASSIFIED_KEY.equals(entry.getKey())) {
                continue;
            }
            builder.append("- ").append(entry.getKey())
                    .append(" | ").append(entry.getLabel())
                    .append(" | ").append(entry.getDescription())
                    .append("\n");
        }
        builder.append("""
                Return JSON using this shape:
                {"key":"catalog key or ai.<slug>","label":"short weakness topic label","description":"one sentence describing the weakness"}
                """);
        return builder.toString();
    }

    private Optional<String> parseAndStore(String rawResponse, Question question) {
        if (rawResponse == null || rawResponse.isBlank()) {
            return Optional.empty();
        }
        String json = rawResponse.strip();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        JsonNode node = objectMapper.readTree(json.substring(start, end + 1));
        String rawKey = text(node, "key");
        String label = text(node, "label");
        String description = text(node, "description");

        String normalizedKey = rawKey == null
                ? ""
                : rawKey.strip().toLowerCase(Locale.ROOT);
        if (TopicWeaknessCatalog.LEGACY_UNCLASSIFIED_KEY.equals(normalizedKey)) {
            return Optional.empty();
        }
        if (!normalizedKey.isEmpty() && catalogRepository.existsById(normalizedKey)) {
            return Optional.of(normalizedKey);
        }
        if (label == null || label.isBlank() || description == null || description.isBlank()) {
            return Optional.empty();
        }
        String generatedKey = normalizedKey.startsWith("ai.")
                ? normalizedKey
                : "ai." + (normalizedKey.isEmpty() ? slug(label) : normalizedKey);
        generatedKey = sanitizeKey(generatedKey);
        if (generatedKey.length() <= "ai.".length()) {
            return Optional.empty();
        }
        if (generatedKey.length() > 100) {
            generatedKey = generatedKey.substring(0, 100);
        }
        if (!catalogRepository.existsById(generatedKey)) {
            String examScope = question.getExam();
            if (examScope != null && examScope.length() > 20) {
                examScope = examScope.substring(0, 20);
            }
            catalogRepository.saveAndFlush(new MisconceptionCatalog(
                    generatedKey,
                    label.length() > 160 ? label.substring(0, 160) : label,
                    description,
                    examScope
            ));
        }
        return Optional.of(generatedKey);
    }

    private String sanitizeKey(String key) {
        String sanitized = key.strip()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_.-]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^[._]+", "")
                .replaceAll("[._]+$", "");
        if (!sanitized.startsWith("ai.")) {
            sanitized = "ai." + sanitized.replaceFirst("^ai[._-]+", "");
        }
        return sanitized;
    }

    private String slug(String label) {
        return label.strip()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_+|_+$", "");
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText().strip() : null;
    }
}
