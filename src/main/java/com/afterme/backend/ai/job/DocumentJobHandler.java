package com.afterme.backend.ai.job;

import com.afterme.backend.ai.client.AiCallException;
import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.ai.prompt.DocumentPrompt;
import com.afterme.backend.documentgeneration.service.DocumentGenerationService;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handoverdocument.dto.DraftSectionInput;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

import java.time.Instant;
import java.util.List;

/**
 * 인수인계서 초안 생성 작업 처리기. 상태 변경·저장은 DocumentGenerationService가 하고,
 * 여기서는 AI 호출, 응답 검증, 실패 분류만 한다.
 */
@Component
@RequiredArgsConstructor
public class DocumentJobHandler implements AiJobHandler {

    private static final Logger log = LoggerFactory.getLogger(DocumentJobHandler.class);

    private final DocumentGenerationService generations;
    private final OpenAiClient openAi;

    @Override
    public String prefix() {
        return "document";
    }

    @Override
    public List<Long> queuedIds(int limit) {
        return generations.queuedIds(limit);
    }

    @Override
    public List<Long> staleIds(Instant staleBefore, int limit) {
        return generations.staleIds(staleBefore, limit);
    }

    @Override
    public void recoverStale(Long id, Instant staleBefore, int maxAttempts) {
        generations.recoverStale(id, staleBefore, maxAttempts);
    }

    @Override
    public void process(Long id, int maxAttempts) {
        var claimed = generations.claim(id);
        if (claimed.isEmpty()) return; // 다른 워커가 먼저 가져갔거나 이미 처리됨

        List<DraftSectionInput> sections;
        String model;
        try {
            var result = openAi.request(DocumentPrompt.SYSTEM, DocumentPrompt.user(claimed.get().input()),
                    DocumentPrompt.SCHEMA_NAME, DocumentPrompt.SCHEMA);
            sections = DocumentPrompt.toSections(result, claimed.get().allowedRevisionIds());
            model = result.model();
        } catch (AiCallException e) {
            handleFailure(id, e.getCode(), e.isRetryable(), maxAttempts);
            return;
        } catch (JacksonException e) {
            handleFailure(id, "AI_OUTPUT_INVALID", true, maxAttempts);
            return;
        }

        try {
            generations.complete(id, sections, model);
        } catch (BusinessException e) {
            // ⑨ 400: 문서 모듈이 AI 결과를 거부(근거 ID 등) → 재요청
            //    403·404·409: 요청자 권한 상실, 업무 삭제, 프로젝트 완료 → 다시 해도 안 됨
            boolean invalidOutput = e.getErrorCode() == ErrorCode.INVALID_INPUT;
            handleFailure(id, invalidOutput ? "AI_OUTPUT_INVALID" : "DOCUMENT_UNAVAILABLE", invalidOutput, maxAttempts);
        }
    }

    @Override
    public Object status(Long userId, Long projectId, String jobId) {
        return generations.status(userId, projectId, jobId);
    }

    @Override
    public Object retry(Long userId, Long projectId, String jobId) {
        return generations.retry(userId, projectId, jobId);
    }

    private void handleFailure(Long id, String code, boolean retryable, int maxAttempts) {
        log.warn("초안 생성 작업 실패 jobId=document-{} code={} retryable={}", id, code, retryable);
        if (retryable) generations.retryOrFail(id, code, maxAttempts);
        else generations.fail(id, code);
    }
}