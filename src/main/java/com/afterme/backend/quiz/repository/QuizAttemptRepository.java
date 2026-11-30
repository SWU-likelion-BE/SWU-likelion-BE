package com.afterme.backend.quiz.repository;

import com.afterme.backend.quiz.domain.QuizAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;
import java.util.List;
import java.util.Collection;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {
    @Query("""
            select attempt.quizSet.projectId as projectId,
                   max(case when attempt.passed = true then 1 else 0 end) as passed
            from QuizAttempt attempt
            where attempt.userId = :userId and attempt.quizSet.projectId in :projectIds
              and attempt.submittedAt is not null
            group by attempt.quizSet.projectId
            """)
    List<ProjectQuizOutcome> findProjectOutcomes(Long userId, Collection<Long> projectIds);

    interface ProjectQuizOutcome {
        Long getProjectId();
        int getPassed();
    }

    List<QuizAttempt> findByQuizSet_IdAndUserIdOrderByAttemptNoAsc(Long quizSetId, Long userId);
    List<QuizAttempt> findByQuizSet_IdInAndUserIdAndSubmittedAtIsNotNullOrderByAttemptNoDesc(
            Collection<Long> quizSetIds, Long userId);
    List<QuizAttempt> findByQuizSet_ProjectIdAndUserIdInAndSubmittedAtIsNotNull(Long projectId, Collection<Long> userIds);
    Optional<QuizAttempt> findFirstByQuizSet_IdAndUserIdOrderByAttemptNoDesc(Long quizSetId, Long userId);
    Optional<QuizAttempt> findByIdAndQuizSet_IdAndUserId(Long id, Long quizSetId, Long userId);
}
