package com.afterme.backend.interview.domain;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/** AI 추가 질문 생성 작업. followUpQuestionId가 비어 있는 SUCCEEDED는 "추가 질문 불필요" 판단이다. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "request_key"}))
@Getter
public class InterviewFollowUpJob {
    public enum Status { QUEUED, RUNNING, SUCCEEDED, FAILED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false) private Long sessionId;
    @Column(nullable = false) private Long questionId;
    @Column(nullable = false) private Long sourceAnswerRevisionId;
    @Column(nullable = false) private Long requestedBy;
    @Column(nullable = false, length = 100) private String requestKey;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status;
    @Column(nullable = false) private int attemptCount;
    private Long followUpQuestionId;
    @Column(length = 100) private String errorCode;
    @Column(length = 50) private String provider;
    @Column(length = 100) private String model;
    @Column(length = 50) private String promptVersion;
    @Column(nullable = false) private Instant createdAt;
    private Instant startedAt;
    private Instant finishedAt;

    protected InterviewFollowUpJob() {
    }

    public static InterviewFollowUpJob queue(Long projectId, Long sessionId, Long questionId, Long sourceRevisionId,
                                             Long userId, String requestKey, Instant now) {
        var job = new InterviewFollowUpJob();
        job.projectId = projectId;
        job.sessionId = sessionId;
        job.questionId = questionId;
        job.sourceAnswerRevisionId = sourceRevisionId;
        job.requestedBy = userId;
        job.requestKey = requestKey;
        job.status = Status.QUEUED;
        job.createdAt = now;
        return job;
    }

    public void start(Instant now) {
        status = Status.RUNNING;
        startedAt = now;
        attemptCount++;
    }

    /** @param followUpQuestionId 생성된 추가 질문. 불필요 판단이면 null */
    public void succeed(Long followUpQuestionId, String provider, String model, String promptVersion, Instant now) {
        this.status = Status.SUCCEEDED;
        this.followUpQuestionId = followUpQuestionId;
        this.provider = provider;
        this.model = model;
        this.promptVersion = promptVersion;
        this.finishedAt = now;
        this.errorCode = null;
    }

    public void fail(String code, Instant now) {
        status = Status.FAILED;
        errorCode = code;
        finishedAt = now;
    }

    /** 자동 재시도·멈춘 작업 복구. 시도 횟수는 유지한다. */
    public void requeue() {
        status = Status.QUEUED;
        startedAt = null;
        finishedAt = null;
        errorCode = null;
    }

    /** 사용자 재시도. 시도 횟수를 초기화한다. */
    public void retry() {
        requeue();
        attemptCount = 0;
    }
}