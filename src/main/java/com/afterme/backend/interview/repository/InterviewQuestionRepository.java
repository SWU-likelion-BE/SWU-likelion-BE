package com.afterme.backend.interview.repository;

import com.afterme.backend.interview.domain.InterviewQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InterviewQuestionRepository extends JpaRepository<InterviewQuestion, Long> {
    List<InterviewQuestion> findAllBySessionIdOrderBySequenceAsc(Long sessionId);

    Optional<InterviewQuestion> findByIdAndSessionId(Long id, Long sessionId);

    long countBySessionIdAndTypeAndTopic(Long sessionId, InterviewQuestion.Type type, String topic);

    @Query("select coalesce(max(q.sequence), 0) from InterviewQuestion q where q.sessionId = :sessionId")
    int findMaxSequence(@Param("sessionId") Long sessionId);
}