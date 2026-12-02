package com.afterme.backend.notification;

import com.afterme.backend.qa.domain.QaOutboxEvent.Type;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
class QaNotificationRepository {
    private static final RowMapper<QaNotification> NOTIFICATION = (row, index) -> {
        OffsetDateTime readAt = row.getObject("read_at", OffsetDateTime.class);
        return new QaNotification(row.getLong("id"), Type.valueOf(row.getString("type")),
                row.getLong("project_id"), row.getLong("thread_id"), row.getObject("reply_id", Long.class),
                row.getObject("created_at", OffsetDateTime.class).toInstant(), readAt == null ? null : readAt.toInstant());
    };

    private final JdbcClient jdbc;

    int publishPending() {
        return jdbc.sql("""
            with pending as (
                select id, type, project_id, thread_id, actor_id, dedupe_key, created_at
                from qa_outbox_event
                where processed_at is null
                order by id
                limit 100
                for update skip locked
            ), recipients as (
                select event.dedupe_key, event.created_at, member.user_id
                from pending event
                join project_participant participant on participant.project_id = event.project_id
                join organization_member member on member.id = participant.member_id
                join app_user recipient on recipient.id = member.user_id
                where event.type = 'QUESTION_CREATED' and participant.role = 'PREDECESSOR'
                  and member.status = 'ACTIVE' and recipient.withdrawn_at is null
                  and member.user_id <> event.actor_id
                union all
                select event.dedupe_key, event.created_at, thread.author_id
                from pending event
                join qa_thread thread on thread.id = event.thread_id
                join app_user recipient on recipient.id = thread.author_id
                where event.type in ('ANSWER_CREATED', 'ANSWER_UPDATED') and recipient.withdrawn_at is null
                  and thread.author_id <> event.actor_id
            ), inserted as (
                insert into qa_notification (recipient_id, dedupe_key, created_at)
                select user_id, dedupe_key, created_at from recipients
                on conflict (recipient_id, dedupe_key) do nothing
            )
            update qa_outbox_event event
            set processed_at = statement_timestamp()
            from pending
            where event.id = pending.id
            """).update();
    }

    List<QaNotification> findInbox(Long recipientId, long offset, int limit) {
        return jdbc.sql("""
            select notification.id, event.type, event.project_id, event.thread_id, event.reply_id,
                   notification.created_at, notification.read_at
            from qa_notification notification
            join qa_outbox_event event on event.dedupe_key = notification.dedupe_key
            where notification.recipient_id = :recipientId
            order by notification.created_at desc, notification.id desc
            limit :limit offset :offset
            """).param("recipientId", recipientId).param("limit", limit).param("offset", offset)
                .query(NOTIFICATION).list();
    }

    Optional<QaNotification> findByRecipientAndId(Long recipientId, Long notificationId) {
        return jdbc.sql("""
            select notification.id, event.type, event.project_id, event.thread_id, event.reply_id,
                   notification.created_at, notification.read_at
            from qa_notification notification
            join qa_outbox_event event on event.dedupe_key = notification.dedupe_key
            where notification.recipient_id = :recipientId and notification.id = :notificationId
            """).param("recipientId", recipientId).param("notificationId", notificationId)
                .query(NOTIFICATION).optional();
    }

    Optional<QaNotification> markRead(Long recipientId, Long notificationId) {
        return jdbc.sql("""
            update qa_notification notification
            set read_at = coalesce(notification.read_at, statement_timestamp())
            from qa_outbox_event event
            where notification.id = :notificationId and notification.recipient_id = :recipientId
              and event.dedupe_key = notification.dedupe_key
            returning notification.id, event.type, event.project_id, event.thread_id, event.reply_id,
                      notification.created_at, notification.read_at
            """).param("recipientId", recipientId).param("notificationId", notificationId)
                .query(NOTIFICATION).optional();
    }
}
