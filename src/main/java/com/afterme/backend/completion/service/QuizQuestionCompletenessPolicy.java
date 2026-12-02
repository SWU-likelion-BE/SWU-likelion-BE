package com.afterme.backend.completion.service;

import com.afterme.backend.completion.port.CompletenessPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.OptionalInt;

/** Scores quiz performance and question resolution for each successor. */
public class QuizQuestionCompletenessPolicy implements CompletenessPolicy {
    public record ParticipantScore(Long userId, Integer score, BigDecimal pageViewRate,
                                   BigDecimal checklistRate, BigDecimal quizScore, BigDecimal questionResolutionRate) {}

    @Override
    public OptionalInt score(ReadinessService.ScoringEvidence evidence) {
        if (!evidence.documents().available() || evidence.participantScores().size() != 1) return OptionalInt.empty();
        Integer score = evidence.participantScores().get(0).score();
        return score == null ? OptionalInt.empty() : OptionalInt.of(score);
    }

    public static ParticipantScore calculate(Long userId, List<ReadinessService.QuizOutcome> quizzes,
                                             long questions, long resolved) {
        if (questions < 0 || resolved < 0 || resolved > questions)
            throw new IllegalArgumentException("Invalid scoring counts");
        BigDecimal questionRate = questions == 0 ? null : percentage(resolved, questions);
        BigDecimal quizRate = null;
        Integer score = null;
        if (quizzes.stream().anyMatch(quiz -> quiz.bestScore() != null)) {
            long quizSum = quizzes.stream().mapToLong(q -> q.bestScore() == null ? 0 : q.bestScore()).sum();
            BigDecimal sum = BigDecimal.valueOf(quizSum);
            BigDecimal versions = BigDecimal.valueOf(quizzes.size());
            quizRate = sum.divide(versions, 10, RoundingMode.DOWN);
            if (questions == 0) {
                score = sum.divideToIntegralValue(versions).intValueExact();
            } else {
                // Use a common denominator so only the final score is rounded down.
                BigDecimal questionCount = BigDecimal.valueOf(questions);
                BigDecimal weightedQuiz = sum.multiply(questionCount).multiply(BigDecimal.valueOf(4));
                BigDecimal weightedQuestions = BigDecimal.valueOf(resolved).multiply(versions).multiply(BigDecimal.valueOf(100));
                BigDecimal denominator = versions.multiply(questionCount).multiply(BigDecimal.valueOf(5));
                score = weightedQuiz.add(weightedQuestions).divideToIntegralValue(denominator).intValueExact();
            }
        }
        return new ParticipantScore(userId, score, null, null, quizRate, questionRate);
    }

    private static BigDecimal percentage(long completed, long total) {
        return BigDecimal.valueOf(completed).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 10, RoundingMode.DOWN);
    }

}
