package com.mistakemap.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.mistakemap.catalog.AdaptiveQuestionRanker.MisconceptionSignal;
import com.mistakemap.catalog.AdaptiveQuestionRanker.QuestionCandidate;
import com.mistakemap.syllabus.SharedSyllabusContext;
import com.mistakemap.syllabus.SharedSyllabusObjective;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AdaptiveQuestionRankerTest {

    private static final MisconceptionSignal DENOMINATOR_SIGNAL = new MisconceptionSignal(
            "arithmetic.denominator_addition",
            "Denominator addition",
            "Adds denominators directly when adding fractions.",
            Set.of("Arithmetic"),
            Set.of("Fractions")
    );

    private static final MisconceptionSignal PERMUTATION_SIGNAL = new MisconceptionSignal(
            "combinatorics.permutation_vs_combination",
            "Permutation versus combination",
            "Counts ordered arrangements when only a selection is required, or vice versa.",
            Set.of("Combinatorics"),
            Set.of("Counting")
    );

    @Test
    void strongMisconceptionMatchComesBeforeTopicMatchAndUnrelatedQuestions() {
        List<QuestionCandidate> candidates = List.of(
                candidate(1L, "Geometry", "Triangles", "geometry.angle_sum_error"),
                candidate(2L, "Probability", "Sample Spaces", "probability.missing_case"),
                candidate(3L, "Arithmetic", "Fractions", "arithmetic.denominator_addition"),
                candidate(4L, "Arithmetic", "Decimals", "arithmetic.decimal_place_value")
        );

        List<QuestionCandidate> ranked = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Confirmed misconception arithmetic.denominator_addition.")
        );

        assertThat(ranked)
                .extracting(QuestionCandidate::id)
                .containsExactly(3L, 4L, 1L, 2L);
    }

    @Test
    void freeTextMemoryMatchesUsingLabelTokensAndFallsBackWhenUnmatchable() {
        List<QuestionCandidate> candidates = List.of(
                candidate(1L, "Geometry", "Triangles", "geometry.angle_sum_error"),
                candidate(2L, "Arithmetic", "Fractions", "arithmetic.denominator_addition")
        );

        List<QuestionCandidate> matched = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Student added denominators.")
        );
        assertThat(matched)
                .extracting(QuestionCandidate::id)
                .containsExactly(2L, 1L);

        List<QuestionCandidate> fallback = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Student enjoys solving music puzzles.")
        );
        assertThat(fallback)
                .extracting(QuestionCandidate::id)
                .containsExactly(1L, 2L);
    }

    @Test
    void freeTextMemoryCanMatchDescriptionTokensAndPreferredTopic() {
        List<QuestionCandidate> candidates = List.of(
                candidate(1L, "Geometry", "Triangles", "geometry.angle_sum_error"),
                candidate(2L, "Arithmetic", "Fractions", "arithmetic.denominator_addition")
        );

        List<QuestionCandidate> descriptionMatch = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Adds denominators when adding fractions.")
        );
        assertThat(descriptionMatch)
                .extracting(QuestionCandidate::id)
                .containsExactly(2L, 1L);

        List<QuestionCandidate> topicOnly = AdaptiveQuestionRanker.rank(
                List.of(
                        candidate(1L, "Geometry", "Triangles", "geometry.angle_sum_error"),
                        candidate(2L, "Arithmetic", "Decimals", "arithmetic.decimal_place_value")
                ),
                List.of(DENOMINATOR_SIGNAL),
                List.of("Arithmetic needs more practice.")
        );
        assertThat(topicOnly)
                .extracting(QuestionCandidate::id)
                .containsExactly(2L, 1L);
    }

    @Test
    void differentConfirmedSignalsProduceDifferentDeterministicOrders() {
        List<QuestionCandidate> candidates = List.of(
                candidate(1L, "Arithmetic", "Fractions", "arithmetic.denominator_addition"),
                candidate(2L, "Combinatorics", "Counting", "combinatorics.permutation_vs_combination"),
                candidate(3L, "Geometry", "Triangles", "geometry.angle_sum_error")
        );

        List<QuestionCandidate> firstStudent = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Confirmed misconception arithmetic.denominator_addition.")
        );
        assertThat(firstStudent)
                .extracting(QuestionCandidate::id)
                .containsExactly(1L, 2L, 3L);

        List<QuestionCandidate> secondStudent = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(PERMUTATION_SIGNAL),
                List.of("Confirmed misconception combinatorics.permutation_vs_combination.")
        );
        assertThat(secondStudent)
                .extracting(QuestionCandidate::id)
                .containsExactly(2L, 1L, 3L);
    }

    @Test
    void emptyMemoryReturnsOrdinaryIdOrderWithoutDuplicates() {
        List<QuestionCandidate> candidates = List.of(
                candidate(2L, "Combinatorics", "Counting", "combinatorics.permutation_vs_combination"),
                candidate(1L, "Arithmetic", "Fractions", "arithmetic.denominator_addition"),
                candidate(2L, "Combinatorics", "Counting", "combinatorics.double_counting")
        );

        List<QuestionCandidate> ranked = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of()
        );

        assertThat(ranked)
                .extracting(QuestionCandidate::id)
                .containsExactly(1L, 2L);
    }

    @Test
    void sharedContextFallsBelowPersonalTiersAndCanOrderUnrelatedQuestions() {
        List<QuestionCandidate> candidates = List.of(
                candidate(1L, "Geometry", "Triangles", "geometry.angle_sum_error"),
                candidate(2L, "Probability", "Sample Spaces", "probability.missing_case"),
                candidate(3L, "Arithmetic", "Fractions", "arithmetic.denominator_addition"),
                candidate(4L, "Arithmetic", "Decimals", "arithmetic.decimal_place_value")
        );
        SharedSyllabusContext sharedContext = new SharedSyllabusContext(List.of(
                new SharedSyllabusObjective(
                        "jee_advanced.geometry.triangles",
                        "JEE_ADVANCED",
                        "Geometry",
                        "Triangles",
                        Set.of("geometry.angle_sum_error")
                )
        ));

        List<QuestionCandidate> personalRanked = AdaptiveQuestionRanker.rank(
                candidates,
                List.of(DENOMINATOR_SIGNAL),
                List.of("Confirmed misconception arithmetic.denominator_addition."),
                sharedContext
        );
        assertThat(personalRanked)
                .extracting(QuestionCandidate::id)
                .containsExactly(3L, 4L, 1L, 2L);

        List<QuestionCandidate> sharedOnlyRanked = AdaptiveQuestionRanker.rank(
                List.of(
                        candidate(1L, "Probability", "Sample Spaces", "probability.missing_case"),
                        candidate(2L, "Geometry", "Triangles", "geometry.angle_sum_error")
                ),
                List.of(DENOMINATOR_SIGNAL),
                List.of("Student enjoys solving music puzzles."),
                sharedContext
        );
        assertThat(sharedOnlyRanked)
                .extracting(QuestionCandidate::id)
                .containsExactly(2L, 1L);

        List<QuestionCandidate> fallback = AdaptiveQuestionRanker.rank(
                List.of(
                        candidate(1L, "Probability", "Sample Spaces", "probability.missing_case"),
                        candidate(2L, "Geometry", "Triangles", "geometry.angle_sum_error")
                ),
                List.of(DENOMINATOR_SIGNAL),
                List.of("Student enjoys solving music puzzles."),
                SharedSyllabusContext.empty()
        );
        assertThat(fallback)
                .extracting(QuestionCandidate::id)
                .containsExactly(1L, 2L);
    }

    private static QuestionCandidate candidate(
            Long id,
            String topic,
            String subtopic,
            String primaryMisconceptionKey
    ) {
        return new QuestionCandidate(
                id,
                topic,
                subtopic,
                primaryMisconceptionKey,
                Set.of(primaryMisconceptionKey)
        );
    }
}
