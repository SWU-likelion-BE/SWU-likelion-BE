package com.afterme.backend.documentgeneration.service;

import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.ai.prompt.DocumentPrompt;
import com.afterme.backend.documentgeneration.domain.DocumentGenerationJob;
import com.afterme.backend.documentgeneration.domain.DocumentGenerationJob.Status;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationJob;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationRequest;
import com.afterme.backend.documentgeneration.repository.DocumentGenerationJobRepository;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handoverdocument.dto.DraftSectionInput;
import com.afterme.backend.handoverdocument.service.HandoverDocumentService;
import com.afterme.backend.handovertask.repository.HandoverTaskRepository;
import com.afterme.backend.interview.domain.AnswerRevision;
import com.afterme.backend.interview.domain.InterviewAnswer;
import com.afterme.backend.interview.domain.InterviewQuestion;
import com.afterme.backend.interview.domain.InterviewSession;
import com.afterme.backend.interview.repository.*;
import com.afterme.backend.learning.service.LearningAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.afterme.backend.handover.domain.ParticipantRole.PREDECESSOR;

/**
 * AI 인수인계서 초안 생성 작업. 가장 최근 인터뷰 확정본의 답변으로 초안을 만들고
 * 문서 모듈(HandoverDocumentService)에 DRAFT 버전으로 저장한다. 업무당 진행 중 작업은 1개.
 * 프로젝트와 작업을 함께 잠글 때는 항상 프로젝트 → 작업 순서로 잠근다.
 */
@Service
@RequiredArgsConstructor
public class DocumentGenerationService {

    public static final String PREFIX = "document-";
    private static final Set<Status> ACTIVE = EnumSet.of(Status.QUEUED, Status.RUNNING);

    private final LearningAccess access;
    private final HandoverTaskRepository tasks;
    private final InterviewSessionRepository sessions;
    private final InterviewConfirmationRepository confirmations;
    private final InterviewQuestionRepository questions;
    private final InterviewAnswerRepository answers;
    private final AnswerRevisionRepository revisions;
    private final HandoverDocumentService documents;
    private final DocumentGenerationJobRepository jobs;
    private final Clock clock;

    /** 워커용: AI 입력과, AI가 근거로 쓸 수 있는 답변 버전 ID(확정본) */
    public record Claimed(DocumentPrompt.Input input, Set<Long> allowedRevisionIds) {
    }

    // ---------- API ----------

    @Transactional
    public GenerationJob request(Long userId, Long projectId, Long taskId, GenerationRequest request) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        tasks.findByIdAndProjectId(taskId, projectId).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));

        // 같은 키로 다시 요청하면 기존 작업 반환
        var existing = jobs.findByTaskIdAndRequestKey(taskId, request.idempotencyKey());
        if (existing.isPresent()) return view(existing.get());

        // ② 인터뷰가 확정 상태여야 하고, 가장 최근 확정본을 입력으로 쓴다
        var session = sessions.findByTaskId(taskId).orElseThrow(() -> error(ErrorCode.CONFLICT));
        if (session.getStatus() != InterviewSession.Status.CONFIRMED) throw error(ErrorCode.CONFLICT);
        var confirmation = confirmations.findFirstBySessionIdOrderByIdDesc(session.getId())
                .orElseThrow(() -> error(ErrorCode.CONFLICT));
        // ③ 업무당 진행 중 작업 1개
        if (jobs.existsByTaskIdAndStatusIn(taskId, ACTIVE)) throw error(ErrorCode.CONFLICT);

        var job = DocumentGenerationJob.queue(projectId, taskId, confirmation.getId(), userId,
                request.idempotencyKey(), clock.instant());
        return view(jobs.save(job));
    }

    @Transactional(readOnly = true)
    public GenerationJob status(Long userId, Long projectId, String jobId) {
        access.role(userId, projectId, PREDECESSOR);
        return view(jobs.findByIdAndProjectId(parseJobId(jobId), projectId)
                .orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND)));
    }

    /** 사용자 재시도: FAILED 작업만. 같은 업무에 진행 중 작업이 있으면 409. */
    @Transactional
    public GenerationJob retry(Long userId, Long projectId, String jobId) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        var job = jobs.findForUpdate(parseJobId(jobId))
                .filter(j -> Objects.equals(j.getProjectId(), projectId))
                .orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.FAILED) throw error(ErrorCode.CONFLICT);
        if (jobs.existsByTaskIdAndStatusIn(job.getTaskId(), ACTIVE)) throw error(ErrorCode.CONFLICT);
        job.retry();
        return view(job);
    }

    // ---------- 워커 ----------

    /** 작업을 RUNNING으로 확보하고 AI 입력을 만든다. 이미 다른 워커가 가져갔으면 빈 값. */
    @Transactional
    public Optional<Claimed> claim(Long id) {
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.QUEUED) return Optional.empty();
        job.start(clock.instant());
        return Optional.of(input(job));
    }

    /** 검증된 섹션을 문서 모듈에 DRAFT로 저장한다. 같은 작업 ID로 다시 불려도 문서 모듈이 기존 버전을 돌려준다. */
    @Transactional
    public void complete(Long id, List<DraftSectionInput> sections, String model) {
        Long projectId = jobs.findProjectIdById(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        access.lock(projectId);
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() == Status.SUCCEEDED) return;
        if (job.getStatus() != Status.RUNNING) throw error(ErrorCode.CONFLICT);

        Long versionId = documents.createDraftFromGeneration(job.getTaskId(), job.getConfirmationId(), sections,
                PREFIX + job.getId(), job.getRequestedBy());
        job.succeed(versionId, OpenAiClient.PROVIDER, model, DocumentPrompt.VERSION, clock.instant());
    }

    @Transactional
    public void fail(Long id, String errorCode) {
        validateCode(errorCode);
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() == Status.SUCCEEDED) throw error(ErrorCode.CONFLICT);
        job.fail(errorCode, clock.instant());
    }

    /** 워커 자동 재시도: 시도 횟수가 남았으면 대기열로, 다 썼으면 실패로 기록한다. */
    @Transactional
    public void retryOrFail(Long id, String errorCode, int maxAttempts) {
        validateCode(errorCode);
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.RUNNING) return;
        if (job.getAttemptCount() < maxAttempts) job.requeue();
        else job.fail(errorCode, clock.instant());
    }

    /** 워커 복구: staleBefore 이전에 시작해 아직 RUNNING인 작업을 되살린다. */
    @Transactional
    public void recoverStale(Long id, Instant staleBefore, int maxAttempts) {
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.RUNNING
                || job.getStartedAt() == null || !job.getStartedAt().isBefore(staleBefore)) return;
        if (job.getAttemptCount() < maxAttempts) job.requeue();
        else job.fail("AI_JOB_STALE", clock.instant());
    }

    public List<Long> queuedIds(int limit) {
        return jobs.findIdsByStatus(Status.QUEUED, PageRequest.of(0, limit));
    }

    public List<Long> staleIds(Instant staleBefore, int limit) {
        return jobs.findIdsByStatusAndStartedAtBefore(Status.RUNNING, staleBefore, PageRequest.of(0, limit));
    }

    // ---------- 내부 ----------

    /** AI 입력: 업무 정보(맥락용) + 확정본의 답변 전부(질문 순서대로) */
    private Claimed input(DocumentGenerationJob job) {
        var task = tasks.findById(job.getTaskId()).orElseThrow();
        Set<Long> allowed = confirmations.findById(job.getConfirmationId()).orElseThrow().getRevisionIds();

        var revisionList = revisions.findAllById(allowed);
        Map<Long, InterviewAnswer> answerById = answers.findAllById(
                        revisionList.stream().map(AnswerRevision::getAnswerId).toList()).stream()
                .collect(Collectors.toMap(InterviewAnswer::getId, a -> a));
        Map<Long, InterviewQuestion> questionById = questions.findAllById(
                        answerById.values().stream().map(InterviewAnswer::getQuestionId).toList()).stream()
                .collect(Collectors.toMap(InterviewQuestion::getId, q -> q));

        var items = revisionList.stream()
                .map(r -> Map.entry(questionById.get(answerById.get(r.getAnswerId()).getQuestionId()), r))
                .sorted(Comparator.comparingInt(e -> e.getKey().getSequence()))
                .map(e -> new DocumentPrompt.Answer(e.getValue().getId(), e.getKey().getTopic(),
                        e.getKey().getContent(), e.getValue().getRawText()))
                .toList();

        var taskInfo = new DocumentPrompt.Task(task.getTitle(), task.getOverview(), task.getDetails());
        return new Claimed(new DocumentPrompt.Input(taskInfo, items), allowed);
    }

    private Long parseJobId(String jobId) {
        try {
            if (jobId == null || !jobId.startsWith(PREFIX)) throw new NumberFormatException();
            return Long.valueOf(jobId.substring(PREFIX.length()));
        } catch (NumberFormatException e) {
            throw error(ErrorCode.RESOURCE_NOT_FOUND);
        }
    }

    private void validateCode(String errorCode) {
        if (errorCode == null || !errorCode.matches("[A-Z0-9_]{1,100}")) throw error(ErrorCode.INVALID_INPUT);
    }

    private GenerationJob view(DocumentGenerationJob job) {
        return new GenerationJob(PREFIX + job.getId(), "HANDOVER_DOCUMENT_DRAFT", job.getTaskId(),
                job.getConfirmationId(), job.getStatus().name(), job.getDocumentVersionId(),
                job.getErrorCode(), job.getCreatedAt());
    }

    private BusinessException error(ErrorCode code) {
        return new BusinessException(code);
    }
}