package com.mistakemap.catalog;

public record QuestionSummary(
        Long id,
        String prompt,
        String exam,
        String topic,
        String subtopic,
        String difficulty,
        String answerType
) {

    public static QuestionSummary from(Question question) {
        return new QuestionSummary(
                question.getId(),
                question.getPrompt(),
                question.getExam(),
                question.getTopic(),
                question.getSubtopic(),
                question.getDifficulty(),
                question.getAnswerType()
        );
    }
}
