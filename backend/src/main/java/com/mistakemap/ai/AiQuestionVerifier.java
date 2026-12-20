package com.mistakemap.ai;

import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Uses the configured AI model to double-check a question's answer and explanation
 * before it is saved, fixing wrong answers or weak explanations. Never throws: when
 * AI is unavailable the original question is returned unchanged.
 */
@Component
public class AiQuestionVerifier {

    private static final Logger logger = LoggerFactory.getLogger(AiQuestionVerifier.class);

    private static final String SYSTEM_PROMPT = """
            You are a strict exam question reviewer.
            Check whether the given question, options, correct answer and explanation are mathematically correct and unambiguous.
            If the correct answer or explanation is wrong, fix it.
            For multiple-choice questions, the verified answer must exactly match one of the given options.
            Always return a single valid JSON object with no markdown, no code fences and no extra text:
            {
              "answerValid": true or false,
              "verifiedCorrectAnswer": "the correct answer",
              "verifiedExplanation": "a clear concise worked explanation",
              "issues": "what was wrong, or empty string if correct"
            }
            """;

    private final AiClient aiClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiQuestionVerifier(AiClient aiClient) {
        this.aiClient = aiClient;
    }

    public record VerifiedQuestion(
            String correctAnswer,
            String explanation,
            boolean corrected
    ) {
    }

    public VerifiedQuestion verify(
            String prompt,
            List<String> options,
            String correctAnswer,
            String explanation,
            String topic,
            String subtopic
    ) {
        if (!aiClient.isConfigured()
                || prompt == null || prompt.isBlank()
                || correctAnswer == null || correctAnswer.isBlank()) {
            return new VerifiedQuestion(correctAnswer, explanation, false);
        }
        try {
            String rawResponse = aiClient.chat(
                    SYSTEM_PROMPT,
                    buildPrompt(prompt, options, correctAnswer, explanation, topic, subtopic)
            );
            VerifiedQuestion verified = parse(
                    rawResponse,
                    options,
                    correctAnswer,
                    explanation
            );
            if (verified != null) {
                return verified;
            }
            logger.warn("AI question verification returned no usable JSON; keeping question as written");
        } catch (RuntimeException exception) {
            logger.warn(
                    "AI question verification failed ({}); keeping question as written",
                    exception.getClass().getSimpleName()
            );
        }
        return new VerifiedQuestion(correctAnswer, explanation, false);
    }

    private String buildPrompt(
            String prompt,
            List<String> options,
            String correctAnswer,
            String explanation,
            String topic,
            String subtopic
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append("Topic: ").append(topic)
                .append(" | Subtopic: ").append(subtopic).append("\n");
        builder.append("Question: ").append(prompt).append("\n");
        if (options != null && !options.isEmpty()) {
            builder.append("Options:\n");
            for (int index = 0; index < options.size(); index++) {
                builder.append((char) ('A' + index)).append(") ")
                        .append(options.get(index)).append("\n");
            }
        }
        builder.append("Given correct answer: ").append(correctAnswer).append("\n");
        builder.append("Given explanation: ")
                .append(explanation == null || explanation.isBlank() ? "(none)" : explanation)
                .append("\n");
        return builder.toString();
    }

    private VerifiedQuestion parse(
            String rawResponse,
            List<String> options,
            String correctAnswer,
            String explanation
    ) {
        if (rawResponse == null || rawResponse.isBlank()) {
            return null;
        }
        String json = rawResponse.strip();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(json.substring(start, end + 1));
        } catch (RuntimeException exception) {
            return null;
        }
        if (node == null || !node.isObject()) {
            return null;
        }

        String verifiedAnswer = text(node, "verifiedCorrectAnswer");
        String verifiedExplanation = text(node, "verifiedExplanation");
        if (verifiedAnswer == null || verifiedAnswer.isBlank()) {
            verifiedAnswer = correctAnswer;
        }
        if (verifiedExplanation == null || verifiedExplanation.isBlank()) {
            verifiedExplanation = explanation;
        }
        if (options != null && !options.isEmpty()) {
            String matched = matchOption(options, verifiedAnswer);
            if (matched == null) {
                verifiedAnswer = correctAnswer;
            } else {
                verifiedAnswer = matched;
            }
        }
        String finalExplanation = verifiedExplanation == null
                ? explanation
                : verifiedExplanation;
        boolean corrected = !verifiedAnswer.equals(correctAnswer)
                || (explanation != null
                        && finalExplanation != null
                        && !finalExplanation.equals(explanation));
        return new VerifiedQuestion(verifiedAnswer, finalExplanation, corrected);
    }

    private String matchOption(List<String> options, String answer) {
        if (answer == null) {
            return null;
        }
        for (String option : options) {
            if (option != null && option.strip().equalsIgnoreCase(answer.strip())) {
                return option;
            }
        }
        String normalized = answer.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() == 1) {
            char letter = normalized.charAt(0);
            int index = letter - 'A';
            if (index >= 0 && index < options.size()) {
                return options.get(index);
            }
        }
        return null;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText().strip() : null;
    }
}
