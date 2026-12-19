package com.mistakemap.catalog;

public record TeacherQuestionResponse(
        Long id,
        String externalKey,
        String exam,
        String topic,
        String subtopic,
        String difficulty,
        String prompt,
        String answerType,
        String correctAnswer,
        String explanation,
        String primaryMisconceptionKey,
        boolean active,
        Long createdBy,
        Long courseId
) {

    public static TeacherQuestionResponse from(Question question) {
        return new TeacherQuestionResponse(
                question.getId(),
                question.getExternalKey(),
                question.getExam(),
                question.getTopic(),
                question.getSubtopic(),
                question.getDifficulty(),
                question.getPrompt(),
                question.getAnswerType(),
                question.getCorrectAnswer(),
                question.getExplanation(),
                question.getPrimaryMisconceptionKey(),
                question.isActive(),
                question.getCreatedBy(),
                question.getCourseId()
        );
    }
}
