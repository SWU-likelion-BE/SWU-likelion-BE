package com.afterme.backend.ai.job;

import com.afterme.backend.ai.client.AiCallException;
import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.ai.prompt.FollowUpPrompt;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.interview.service.FollowUpJobService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

import java.time.Instant;
import java.util.List;

/**
 * 인터뷰 추가 질문 작업 처리기. 상태 변경·저장은 FollowUpJobService가 하고, 여기서는 AI 호출과 실패 분류만 한다.
 */
@Component
@RequiredArgsConstructor
public class FollowUpJobHandler implements AiJobHandler {

    private static final Logger log = LoggerFactory.getLogger(FollowUpJobHandler.class);

    private final FollowUpJobService followUps;
    private final OpenAiClient openAi;

    @Override
    public String prefix() {
        return "followup";
    }

    @Override
    public List<Long> queuedIds(int limit) {
        return followUps.queuedIds(limit);
    }

    @Override
    public List<Long> staleIds(Instant staleBefore, int limit) {
        return followUps.staleIds(staleBefore, limit);
    }

    @Override
    public void recoverStale(Long id, Instant staleBefore, int maxAttempts) {
        followUps.recoverStale(id, staleBefore, maxAttempts);
    }

    @Override
    public void process(Long id, int maxAttempts) {
        var input = followUps.claim(id);
        if (input.isEmpty()) return; // 다른 워커가 먼저 가져갔거나 이미 처리됨

        FollowUpPrompt.Decision decision;
        String model;
        try {
            var result = openAi.request(FollowUpPrompt.SYSTEM, FollowUpPrompt.user(input.get()),
                    FollowUpPrompt.SCHEMA_NAME, FollowUpPrompt.SCHEMA);
            decision = FollowUpPrompt.toDecision(result);
            model = result.model();
        } catch (AiCallException e) {
            handleFailure(id, e.getCode(), e.isRetryable(), maxAttempts);
            return;
        } catch (JacksonException e) {
            handleFailure(id, "AI_OUTPUT_INVALID", true, maxAttempts);
            return;
        }

        try {
            followUps.complete(id, decision, model);
        } catch (BusinessException e) {
            // 그사이 프로젝트가 완료됐거나 질문이 사라진 경우: 다시 해도 안 됨
            handleFailure(id, "FOLLOW_UP_UNAVAILABLE", false, maxAttempts);
        }
    }

    @Override
    public Object status(Long userId, Long projectId, String jobId) {
        return followUps.status(userId, projectId, jobId);
    }

    @Override
    public Object retry(Long userId, Long projectId, String jobId) {
        return followUps.retry(userId, projectId, jobId);
    }

    private void handleFailure(Long id, String code, boolean retryable, int maxAttempts) {
        log.warn("추가 질문 작업 실패 jobId=followup-{} code={} retryable={}", id, code, retryable);
        if (retryable) followUps.retryOrFail(id, code, maxAttempts);
        else followUps.fail(id, code);
    }
}