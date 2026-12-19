package com.mistakemap.catalog;

import com.mistakemap.auth.AppUser;
import java.util.Objects;

public final class QuestionAccessPolicy {

    private QuestionAccessPolicy() {
    }

    public static boolean isPublicCatalog(Question question) {
        return question != null
                && question.getVisibility() == QuestionVisibility.PUBLIC_CATALOG
                && question.getCreatedBy() == null
                && question.getCourseId() == null
                && question.getTargetStudentId() == null
                && question.getParentQuestionId() == null
                && !question.isGeneratedByAi();
    }

    public static boolean isEligibleForStudent(Question question, AppUser student) {
        if (question == null || student == null || question.getVisibility() == null) {
            return false;
        }
        if (question.getVisibility() == QuestionVisibility.PUBLIC_CATALOG) {
            return isPublicCatalog(question);
        }
        if (question.getVisibility() != QuestionVisibility.RESTRICTED) {
            return false;
        }
        if (question.getTargetStudentId() != null
                && !Objects.equals(question.getTargetStudentId(), student.getId())) {
            return false;
        }
        return question.getCourseId() != null
                && student.getCourseId() != null
                && Objects.equals(question.getCourseId(), student.getCourseId());
    }
}
