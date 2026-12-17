package com.mistakemap.syllabus;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SharedSyllabusSpaceResolverTest {

    private final SharedSyllabusSpaceResolver resolver = new SharedSyllabusSpaceResolver();

    @Test
    void resolvesFixedSharedSpaceDistinctFromStudentSpaces() {
        String first = resolver.resolve();
        String second = resolver.resolve();

        assertThat(first)
                .isEqualTo(SharedSyllabusSpaceResolver.SHARED_SYLLABUS_SPACE)
                .isEqualTo(second)
                .isNotEqualTo("student_1")
                .isNotEqualTo("student_2")
                .doesNotStartWith("student_");
    }
}
