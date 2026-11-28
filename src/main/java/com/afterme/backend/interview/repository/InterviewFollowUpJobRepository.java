package com.afterme.backend.interview.repository;

import com.afterme.backend.interview.domain.InterviewFollowUpJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InterviewFollowUpJobRepository extends JpaRepository<InterviewFollowUpJob, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from InterviewFollowUpJob j where j.id = :id")
    Optional<InterviewFollowUpJob> findForUpdate(@Param("id") Long id);

    /** 잠금 순서(프로젝트 → 작업)를 지키려고, 작업을 잠그기 전에 프로젝트 ID만 먼저 읽는다. */
    @Query("select j.projectId from InterviewFollowUpJob j where j.id = :id")
    Optional<Long> findProjectIdById(@Param("id") Long id);

    Optional<InterviewFollowUpJob> findByIdAndProjectId(Long id, Long projectId);

    Optional<InterviewFollowUpJob> findBySessionIdAndRequestKey(Long sessionId, String requestKey);

    boolean existsBySessionIdAndStatusIn(Long sessionId, Collection<InterviewFollowUpJob.Status> statuses);

    @Query("select j.id from InterviewFollowUpJob j where j.status = :status order by j.id")
    List<Long> findIdsByStatus(@Param("status") InterviewFollowUpJob.Status status, Pageable pageable);

    @Query("select j.id from InterviewFollowUpJob j where j.status = :status and j.startedAt < :before order by j.id")
    List<Long> findIdsByStatusAndStartedAtBefore(@Param("status") InterviewFollowUpJob.Status status,
                                                 @Param("before") Instant before, Pageable pageable);
}