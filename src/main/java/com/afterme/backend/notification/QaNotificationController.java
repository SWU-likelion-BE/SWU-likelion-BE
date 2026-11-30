package com.afterme.backend.notification;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.global.response.ApiResponse;
import com.afterme.backend.global.security.LoginUserId;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
class QaNotificationController {
    private final QaNotificationRepository notifications;

    @GetMapping
    ApiResponse<QaNotification.Page> list(@LoginUserId Long userId,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<QaNotification> rows = notifications.findInbox(userId, (long) page * size, size + 1);
        boolean hasNext = rows.size() > size;
        List<QaNotification> items = hasNext ? rows.subList(0, size) : rows;
        return ApiResponse.of(new QaNotification.Page(items, page, size, hasNext));
    }

    @GetMapping("/{notificationId}")
    ApiResponse<QaNotification> detail(@LoginUserId Long userId, @PathVariable Long notificationId) {
        return ApiResponse.of(notifications.findByRecipientAndId(userId, notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)));
    }

    @PutMapping("/{notificationId}/read")
    ApiResponse<QaNotification> markRead(@LoginUserId Long userId, @PathVariable Long notificationId) {
        return ApiResponse.of(notifications.markRead(userId, notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)));
    }
}
