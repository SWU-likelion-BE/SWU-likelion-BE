package com.afterme.backend.notification;

import com.afterme.backend.qa.domain.QaOutboxEvent.Type;

import java.time.Instant;
import java.util.List;

public record QaNotification(Long id, Type type, Long projectId, Long threadId, Long replyId,
                             Instant createdAt, Instant readAt) {
    public record Page(List<QaNotification> items, int page, int size, boolean hasNext) {}
}
