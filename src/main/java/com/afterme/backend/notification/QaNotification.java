package com.afterme.backend.notification;

import com.afterme.backend.qa.domain.QaOutboxEvent.Type;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record QaNotification(Long id, Type type, Long projectId, Long threadId, Long replyId,
                             Instant createdAt, Instant readAt) {
    @JsonProperty("message")
    public String message() {
        return switch (type) {
            case QUESTION_CREATED -> "새 인수인계 질문이 등록되었습니다.";
            case ANSWER_CREATED -> "인수인계 질문에 답변이 등록되었습니다.";
            case ANSWER_UPDATED -> "인수인계 질문의 답변이 수정되었습니다.";
        };
    }

    @JsonProperty("target")
    public Target target() {
        return new Target(projectId, threadId, replyId);
    }

    public record Target(Long projectId, Long threadId, Long replyId) {}
    public record Page(List<QaNotification> items, int page, int size, boolean hasNext) {}
}
