package com.afterme.backend.handoverdocument.repository;

import com.afterme.backend.handoverdocument.dto.DocumentReadResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Repository
@RequiredArgsConstructor
public class DocumentReadRepository {
    private final JdbcClient jdbc;

    public DocumentReadResponse record(Long versionId, Long userId, Instant now) {
        return jdbc.sql("""
                insert into handover_document_version_read (version_id, user_id, first_read_at, last_read_at)
                values (:versionId, :userId, :now, :now)
                on conflict (version_id, user_id) do update
                   set last_read_at = greatest(handover_document_version_read.last_read_at, excluded.last_read_at)
                returning first_read_at, last_read_at, acknowledged_at
                """)
                .param("versionId", versionId)
                .param("userId", userId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query((row, index) -> {
                    OffsetDateTime acknowledgedAt = row.getObject("acknowledged_at", OffsetDateTime.class);
                    return new DocumentReadResponse(
                            row.getObject("first_read_at", OffsetDateTime.class).toInstant(),
                            row.getObject("last_read_at", OffsetDateTime.class).toInstant(),
                            acknowledgedAt == null ? null : acknowledgedAt.toInstant());
                })
                .single();
    }
}
