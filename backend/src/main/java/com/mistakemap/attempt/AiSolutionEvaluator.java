package com.mistakemap.attempt;

import com.mistakemap.ai.AiClient;
import com.mistakemap.catalog.Question;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Uses the configured AI model to verify a question's stored correct answer and
 * explanation, then evaluates the student's wrong answer against it.
 * Never throws: falls back to the stored question data when AI is unavailable.
 */
@Component
public class AiSolutionEvaluator {

    private static final Logger logger = LoggerFactory.getLogger(AiSolutionEvaluator.class);

    private static final String SYSTEM_PROMPT = """
            You are a strict exam grader and solution checker.
            First verify whether the given correct answer and explanation are mathematically correct and match the options.
            Then evaluate the student's submitted answer and reasoning against the verified correct answer.
            Always return a single valid JSON object with no markdown, no code fences and no extra text:
            {
              "questionAnswerValid": true or false,
              "verifiedCorrectAnswer": "the correct answer (for multiple choice, exactly one of the given options)",
              "verifiedExplanation": "a clear step-by-step worked solution",
              "feedback": "one or two sentences explaining what went wrong in the student's answer or reasoning",
              "solution": "a concise step-by-step solution the student can learn from"
            }
            """;

    private final AiClient aiClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiSolutionEvaluator(AiClient aiClient) {
        this.aiClient = aiClient;
    }

    public record Evaluation(
            String feedback,
            String solution,
            String verifiedCorrectAnswer,
            String verifiedExplanation,
            boolean storedAnswerValid
    ) {
    }

    public Evaluation evaluate(
            Question question,
            String submittedAnswer,
            String reasoning
    ) {
        if (!aiClient.isConfigured()) {
            return fallback(question, submittedAnswer);
        }
        try {
            String rawResponse = aiClient.chat(
                    SYSTEM_PROMPT,
                    buildUserPrompt(question, submittedAnswer, reasoning)
            );
            Evaluation parsed = parse(rawResponse, question, submittedAnswer);
            if (parsed != null) {
                return parsed;
            }
            logger.warn(
                    "AI solution check for question {} returned no usable JSON; using stored answer",
                    question.getExternalKey()
            );
        } catch (RuntimeException exception) {
            logger.warn(
                    "AI solution check failed for question {} ({}); using stored answer",
                    question.getExternalKey(),
                    exception.getClass().getSimpleName()
            );
        }
        return fallback(question, submittedAnswer);
    }

    private String buildUserPrompt(
            Question question,
            String submittedAnswer,
            String reasoning
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append("Topic: ").append(question.getTopic())
                .append(" | Subtopic: ").append(question.getSubtopic()).append("\n");
        builder.append("Question: ").append(question.getPrompt()).append("\n");
        List<String> options = question.getOptions();
        if (!options.isEmpty()) {
            builder.append("Options:\n");
            for (int index = 0; index < options.size(); index++) {
                builder.append((char) ('A' + index)).append(") ")
                        .append(options.get(index)).append("\n");
            }
        }
        builder.append("Stored correct answer: ").append(question.getCorrectAnswer()).append("\n");
        builder.append("Stored explanation: ").append(question.getExplanation()).append("\n");
        builder.append("Student submitted answer: ").append(submittedAnswer).append("\n");
        builder.append("Student reasoning: ")
                .append(reasoning == null || reasoning.isBlank() ? "(not provided)" : reasoning)
                .append("\n");
        return builder.toString();
    }

    private Evaluation parse(
            String rawResponse,
            Question question,
            String submittedAnswer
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

        boolean storedAnswerValid = booleanValue(node.get("questionAnswerValid"), true);
        String storedAnswer = question.getCorrectAnswer();
        String verifiedExplanation = text(node, "verifiedExplanation");
        if (verifiedExplanation == null || verifiedExplanation.isBlank()) {
            verifiedExplanation = question.getExplanation();
        }
        String verifiedCorrectAnswer = text(node, "verifiedCorrectAnswer");
        if (verifiedCorrectAnswer == null || verifiedCorrectAnswer.isBlank()) {
            verifiedCorrectAnswer = storedAnswer;
        }
        List<String> options = question.getOptions();
        if (!options.isEmpty()) {
            String matchedOption = matchOption(options, verifiedCorrectAnswer);
            if (matchedOption == null) {
                storedAnswerValid = true;
                verifiedCorrectAnswer = storedAnswer;
            } else {
                verifiedCorrectAnswer = matchedOption;
            }
        }
        if (storedAnswer != null
                && storedAnswer.equalsIgnoreCase(verifiedCorrectAnswer == null ? "" : verifiedCorrectAnswer)) {
            storedAnswerValid = true;
        }

        String feedback = text(node, "feedback");
        if (feedback == null || feedback.isBlank()) {
            feedback = defaultFeedback(storedAnswer, submittedAnswer);
        }
        String solution = text(node, "solution");
        if (solution == null || solution.isBlank()) {
            solution = verifiedExplanation;
        }
        return new Evaluation(
                feedback,
                solution,
                verifiedCorrectAnswer,
                verifiedExplanation,
                storedAnswerValid
        );
    }

    private Evaluation fallback(Question question, String submittedAnswer) {
        String explanation = question.getExplanation();
        String solution = explanation == null || explanation.isBlank()
                ? "The correct answer is " + question.getCorrectAnswer() + "."
                : explanation;
        return new Evaluation(
                defaultFeedback(question.getCorrectAnswer(), submittedAnswer),
                solution,
                question.getCorrectAnswer(),
                explanation,
                true
        );
    }

    private String defaultFeedback(String correctAnswer, String submittedAnswer) {
        return "Your answer \"" + submittedAnswer
                + "\" does not match the correct answer \""
                + correctAnswer + "\".";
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

    private boolean booleanValue(JsonNode value, boolean fallback) {
        if (value == null || value.isNull()) {
            return fallback;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        if (value.isTextual()) {
            String text = value.asText().strip();
            if (text.equalsIgnoreCase("true")) {
                return true;
            }
            if (text.equalsIgnoreCase("false")) {
                return false;
            }
        }
        return fallback;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText().strip() : null;
    }
}
