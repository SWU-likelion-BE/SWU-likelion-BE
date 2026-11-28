package com.afterme.backend.documentgeneration.domain;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.Instant;

/** AI 인수인계서 초안 생성 작업. 성공하면 documentVersionId에 생성된 DRAFT 버전이 들어간다. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"task_id", "request_key"}))
@Getter
public class DocumentGenerationJob {
    public enum Status { QUEUED, RUNNING, SUCCEEDED, FAILED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false) private Long taskId;
    @Column(nullable = false) private Long confirmationId;
    @Column(nullable = false) private Long requestedBy;
    @Column(nullable = false, length = 100) private String requestKey;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status;
    @Column(nullable = false) private int attemptCount;
    private Long documentVersionId;
    @Column(length = 100) private String errorCode;
    @Column(length = 50) private String provider;
    @Column(length = 100) private String model;
    @Column(length = 50) private String promptVersion;
    @Column(nullable = false) private Instant createdAt;
    private Instant startedAt;
    private Instant finishedAt;

    protected DocumentGenerationJob() {
    }

    public static DocumentGenerationJob queue(Long projectId, Long taskId, Long confirmationId, Long userId,
                                              String requestKey, Instant now) {
        var job = new DocumentGenerationJob();
        job.projectId = projectId;
        job.taskId = taskId;
        job.confirmationId = confirmationId;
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

    public void succeed(Long documentVersionId, String provider, String model, String promptVersion, Instant now) {
        this.status = Status.SUCCEEDED;
        this.documentVersionId = documentVersionId;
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