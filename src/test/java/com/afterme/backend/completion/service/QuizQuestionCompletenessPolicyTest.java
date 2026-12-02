package com.afterme.backend.completion.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuizQuestionCompletenessPolicyTest {
    @Test void weighsQuizEightyPercentAndQuestionResolutionTwentyPercent() {
        var score = calculate(List.of(85), 4, 3);
        assertThat(score.score()).isEqualTo(83);
        assertThat(score.quizScore()).isEqualByComparingTo("85");
        assertThat(score.questionResolutionRate()).isEqualByComparingTo("75");
        assertThat(score.pageViewRate()).isNull();
        assertThat(score.checklistRate()).isNull();
    }

    @Test void noQuestionsUsesTheQuizAverageAndRoundsDownOnce() {
        var score = calculate(List.of(85, 88), 0, 0);
        assertThat(score.score()).isEqualTo(86);
        assertThat(score.questionResolutionRate()).isNull();
    }

    @Test void awaitsFirstSubmissionAndThenCountsUnattemptedVersionsAsZero() {
        assertThat(calculate(Arrays.asList(null, null), 1, 1).score()).isNull();
        var score = calculate(Arrays.asList(100, null), 1, 1);
        assertThat(score.quizScore()).isEqualByComparingTo("50");
        assertThat(score.score()).isEqualTo(60);
    }

    @Test void exactFractionsAreCombinedBeforeRounding() {
        assertThat(calculate(List.of(100, 99, 98), 3, 2).score()).isEqualTo(92);
        assertThat(calculate(List.of(80, 20, 60), 3, 2).score()).isEqualTo(56);
    }

    @Test void rejectsInvalidQuestionCounts() {
        assertThatThrownBy(() -> calculate(List.of(100), 1, 2)).isInstanceOf(IllegalArgumentException.class);
    }

    private QuizQuestionCompletenessPolicy.ParticipantScore calculate(List<Integer> scores, int questions, int resolved) {
        var quizzes = IntStream.range(0, scores.size())
                .mapToObj(index -> new ReadinessService.QuizOutcome(1L, (long) index, scores.get(index), false))
                .toList();
        return QuizQuestionCompletenessPolicy.calculate(1L, quizzes, questions, resolved);
    }
}
