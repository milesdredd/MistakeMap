package com.mistakemap.catalog;

import com.mistakemap.attempt.Attempt;
import java.time.Instant;
import java.util.List;

public record StudentCourseQuestionResponse(
        Long id,
        String prompt,
        String exam,
        String topic,
        String subtopic,
        String difficulty,
        String answerType,
        List<String> options,
        boolean generatedByAi,
        boolean studentOnly,
        boolean attempted,
        Boolean correct,
        String submittedAnswer,
        Long attemptId,
        Instant submittedAt
) {

    public static StudentCourseQuestionResponse from(Question question, Attempt attempt) {
        return new StudentCourseQuestionResponse(
                question.getId(),
                question.getPrompt(),
                question.getExam(),
                question.getTopic(),
                question.getSubtopic(),
                question.getDifficulty(),
                question.getAnswerType(),
                question.getOptions(),
                question.isGeneratedByAi(),
                question.isStudentOnly(),
                attempt != null,
                attempt == null ? null : attempt.isCorrect(),
                attempt == null ? null : attempt.getSubmittedAnswer(),
                attempt == null ? null : attempt.getId(),
                attempt == null ? null : attempt.getSubmittedAt()
        );
    }
}
