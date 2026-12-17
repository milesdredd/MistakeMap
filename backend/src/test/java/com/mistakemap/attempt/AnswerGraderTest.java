package com.mistakemap.attempt;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AnswerGraderTest {

    private final AnswerGrader grader = new AnswerGrader();

    @Test
    void normalizesWhitespaceCaseAndFractionSpacing() {
        assertThat(grader.normalize("  5 /  6 ")).isEqualTo("5/6");
        assertThat(grader.normalize("cannot_be_determined"))
                .isEqualTo("CANNOT_BE_DETERMINED");
        assertThat(grader.normalize("  true  ")).isEqualTo("TRUE");
    }

    @Test
    void gradesExactSeededAnswersDeterministically() {
        assertThat(grader.isCorrect("5/6", " 5 / 6 ")).isTrue();
        assertThat(grader.isCorrect("FALSE", " false ")).isTrue();
        assertThat(grader.isCorrect("CANNOT_BE_DETERMINED", "cannot_be_determined")).isTrue();
        assertThat(grader.isCorrect("5/6", "2/5")).isFalse();
        assertThat(grader.isCorrect("5/6", "10/12")).isFalse();
        assertThat(grader.isCorrect("10", "eleven")).isFalse();
        assertThat(grader.isCorrect("5/6", null)).isFalse();
    }
}
