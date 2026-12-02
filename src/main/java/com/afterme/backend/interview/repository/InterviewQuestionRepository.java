package com.afterme.backend.interview.repository;

import com.afterme.backend.interview.domain.InterviewQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface InterviewQuestionRepository extends JpaRepository<InterviewQuestion, Long> {
    List<InterviewQuestion> findAllBySessionIdOrderBySequenceAsc(Long sessionId);

    Optional<InterviewQuestion> findByIdAndSessionId(Long id, Long sessionId);

    long countBySessionIdAndTypeAndTopic(Long sessionId, InterviewQuestion.Type type, String topic);

    @Query("select coalesce(max(q.sequence), 0) from InterviewQuestion q where q.sessionId = :sessionId")
    int findMaxSequence(@Param("sessionId") Long sessionId);

    /** 세션별 필수 질문 수와, 그중 최신 답변이 있는 질문 수 */
    @Query("""
            select q.sessionId as sessionId, count(q.id) as required, count(a.currentRevisionId) as answered
            from InterviewQuestion q left join InterviewAnswer a on a.questionId = q.id
            where q.sessionId in :sessionIds and q.required = true
            group by q.sessionId
            """)
    List<RequiredCount> countRequiredBySession(@Param("sessionIds") Collection<Long> sessionIds);

    interface RequiredCount {
        Long getSessionId();

        Long getRequired();

        Long getAnswered();
    }
}