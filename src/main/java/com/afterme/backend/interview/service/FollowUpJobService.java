package com.afterme.backend.interview.service;

import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.ai.prompt.FollowUpPrompt;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.interview.domain.InterviewFollowUpJob;
import com.afterme.backend.interview.domain.InterviewFollowUpJob.Status;
import com.afterme.backend.interview.domain.InterviewQuestion;
import com.afterme.backend.interview.domain.InterviewSession;
import com.afterme.backend.interview.dto.InterviewDtos.FollowUpJob;
import com.afterme.backend.interview.dto.InterviewDtos.FollowUpRequest;
import com.afterme.backend.interview.repository.*;
import com.afterme.backend.learning.service.LearningAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

import static com.afterme.backend.handover.domain.ParticipantRole.PREDECESSOR;

/**
 * AI 추가 질문 생성 작업. 같은 주제의 추가 질문은 세션당 최대 2개, 진행 중 작업은 세션당 1개.
 * 프로젝트와 작업을 함께 잠글 때는 항상 프로젝트 → 작업 순서로 잠근다(교착 방지).
 */
@Service
@RequiredArgsConstructor
public class FollowUpJobService {

    public static final String PREFIX = "followup-";
    static final Set<Status> ACTIVE = EnumSet.of(Status.QUEUED, Status.RUNNING);
    private static final int MAX_FOLLOW_UPS_PER_TOPIC = 2;

    private final LearningAccess access;
    private final InterviewSessionRepository sessions;
    private final InterviewQuestionRepository questions;
    private final InterviewAnswerRepository answers;
    private final AnswerRevisionRepository revisions;
    private final InterviewFollowUpJobRepository jobs;
    private final Clock clock;

    // ---------- API ----------

    @Transactional
    public FollowUpJob request(Long userId, Long projectId, Long sessionId, FollowUpRequest request) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        sessions.findByIdAndProjectId(sessionId, projectId).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));

        // 같은 키로 다시 요청하면 기존 작업 반환
        var existing = jobs.findBySessionIdAndRequestKey(sessionId, request.idempotencyKey());
        if (existing.isPresent()) {
            if (!existing.get().getQuestionId().equals(request.questionId())) throw error(ErrorCode.CONFLICT);
            return view(existing.get());
        }

        var question = questions.findByIdAndSessionId(request.questionId(), sessionId)
                .orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        var answer = answers.findByQuestionId(question.getId())
                .filter(a -> a.getCurrentRevisionId() != null)
                .orElseThrow(() -> error(ErrorCode.CONFLICT)); // 답변이 없으면 판단할 게 없음
        if (jobs.existsBySessionIdAndStatusIn(sessionId, ACTIVE)) throw error(ErrorCode.CONFLICT); // ③ 한 번에 하나
        if (followUpCount(question) >= MAX_FOLLOW_UPS_PER_TOPIC) throw error(ErrorCode.CONFLICT); // ② 주제당 2회

        var job = InterviewFollowUpJob.queue(projectId, sessionId, question.getId(), answer.getCurrentRevisionId(),
                userId, request.idempotencyKey(), clock.instant());
        return view(jobs.save(job));
    }

    @Transactional(readOnly = true)
    public FollowUpJob status(Long userId, Long projectId, String jobId) {
        access.role(userId, projectId, PREDECESSOR);
        return view(jobs.findByIdAndProjectId(parseJobId(jobId), projectId)
                .orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND)));
    }

    /** 사용자 재시도: FAILED 작업만. 같은 세션에 진행 중 작업이 있으면 409. */
    @Transactional
    public FollowUpJob retry(Long userId, Long projectId, String jobId) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        var job = jobs.findForUpdate(parseJobId(jobId))
                .filter(j -> Objects.equals(j.getProjectId(), projectId))
                .orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.FAILED) throw error(ErrorCode.CONFLICT);
        if (jobs.existsBySessionIdAndStatusIn(job.getSessionId(), ACTIVE)) throw error(ErrorCode.CONFLICT);
        job.retry();
        return view(job);
    }

    // ---------- 워커 ----------

    /** 작업을 RUNNING으로 확보하고 AI 입력을 만든다. 이미 다른 워커가 가져갔으면 빈 값. */
    @Transactional
    public Optional<FollowUpPrompt.Input> claim(Long id) {
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() != Status.QUEUED) return Optional.empty();
        job.start(clock.instant());
        return Optional.of(input(job));
    }

    /** AI 판단 저장. 필요하면 추가 질문을 만들고, 확정된 세션이면 진행 중으로 되돌린다. */
    @Transactional
    public void complete(Long id, FollowUpPrompt.Decision decision, String model) {
        Long projectId = jobs.findProjectIdById(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        access.mutable(access.lock(projectId));
        var job = jobs.findForUpdate(id).orElseThrow(() -> error(ErrorCode.RESOURCE_NOT_FOUND));
        if (job.getStatus() == Status.SUCCEEDED) return;
        if (job.getStatus() != Status.RUNNING) throw error(ErrorCode.CONFLICT);

        Instant now = clock.instant();
        Long followUpId = null;
        var parent = questions.findById(job.getQuestionId()).orElseThrow();
        // 요청 이후 한도가 찼으면 질문 없이 끝낸다
        if (decision.needed() && followUpCount(parent) < MAX_FOLLOW_UPS_PER_TOPIC) {
            int sequence = questions.findMaxSequence(job.getSessionId()) + 1;
            followUpId = questions.save(InterviewQuestion.followUp(parent, job.getSourceAnswerRevisionId(),
                    decision.question(), sequence, now)).getId();
            var session = sessions.findById(job.getSessionId()).orElseThrow();
            if (session.getStatus() == InterviewSession.Status.CONFIRMED) session.reopen(now); // ⑥
        }
        job.succeed(followUpId, OpenAiClient.PROVIDER, model, FollowUpPrompt.VERSION, now);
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

    /** AI 입력: 대상 질문·답변 + 같은 주제에서 이미 오간 문답 */
    private FollowUpPrompt.Input input(InterviewFollowUpJob job) {
        var target = questions.findById(job.getQuestionId()).orElseThrow();
        String answer = revisions.findById(job.getSourceAnswerRevisionId()).orElseThrow().getRawText();

        var sameTopic = questions.findAllBySessionIdOrderBySequenceAsc(job.getSessionId()).stream()
                .filter(q -> q.getTopic().equals(target.getTopic()) && !q.getId().equals(target.getId()))
                .toList();
        var currentRevisionIds = answers.findAllByQuestionIdIn(sameTopic.stream().map(InterviewQuestion::getId).toList())
                .stream().filter(a -> a.getCurrentRevisionId() != null)
                .collect(HashMap<Long, Long>::new, (m, a) -> m.put(a.getQuestionId(), a.getCurrentRevisionId()), Map::putAll);
        var textById = new HashMap<Long, String>();
        revisions.findAllById(currentRevisionIds.values()).forEach(r -> textById.put(r.getId(), r.getRawText()));

        var previous = sameTopic.stream()
                .map(q -> new FollowUpPrompt.Exchange(q.getContent(), textById.get(currentRevisionIds.get(q.getId()))))
                .toList();
        return new FollowUpPrompt.Input(target.getTopic(), target.getContent(), answer, previous);
    }

    private long followUpCount(InterviewQuestion question) {
        return questions.countBySessionIdAndTypeAndTopic(question.getSessionId(),
                InterviewQuestion.Type.FOLLOW_UP, question.getTopic());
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

    private FollowUpJob view(InterviewFollowUpJob job) {
        return new FollowUpJob(PREFIX + job.getId(), "INTERVIEW_FOLLOW_UP", job.getSessionId(), job.getQuestionId(),
                job.getStatus().name(), job.getFollowUpQuestionId(), job.getErrorCode(), job.getCreatedAt());
    }

    private BusinessException error(ErrorCode code) {
        return new BusinessException(code);
    }
}