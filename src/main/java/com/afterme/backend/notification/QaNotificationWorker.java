package com.afterme.backend.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "notification.worker.enabled", havingValue = "true", matchIfMissing = true)
class QaNotificationWorker {
    private final QaNotificationRepository notifications;

    @Scheduled(fixedDelayString = "${notification.worker.poll-delay-ms:5000}")
    void publishPending() {
        notifications.publishPending();
    }
}
