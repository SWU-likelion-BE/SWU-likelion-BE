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

    @Query("""
            select attempt.quizSet.projectId as projectId,
                   count(distinct case when attempt.passed = true then attempt.userId else null end) as passedCount
            from QuizAttempt attempt
            where attempt.quizSet.projectId in :projectIds and attempt.submittedAt is not null
              and exists (
                  select participant.id from ProjectParticipant participant
                  where participant.project.id = attempt.quizSet.projectId
                    and participant.member.user.id = attempt.userId
                    and participant.role = com.afterme.backend.handover.domain.ParticipantRole.SUCCESSOR
                    and participant.member.status = com.afterme.backend.organization.domain.OrganizationMemberStatus.ACTIVE
              )
            group by attempt.quizSet.projectId
            """)
    List<SuccessorQuizOutcome> findSuccessorOutcomes(Collection<Long> projectIds);

    interface SuccessorQuizOutcome {
        Long getProjectId();
        long getPassedCount();
    }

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
