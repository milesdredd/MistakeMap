package com.mistakemap.attempt;

import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class AnswerGrader {

    public boolean isCorrect(String expectedAnswer, String submittedAnswer) {
        if (expectedAnswer == null || submittedAnswer == null) {
            return false;
        }
        return normalize(expectedAnswer).equals(normalize(submittedAnswer));
    }

    public String normalize(String value) {
        String normalized = value.strip()
                .replaceAll("\\s+", " ")
                .toUpperCase(Locale.ROOT);
        return normalized.replaceAll("\\s*/\\s*", "/");
    }
}
