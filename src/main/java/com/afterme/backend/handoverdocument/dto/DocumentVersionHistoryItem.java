package com.afterme.backend.handoverdocument.dto;

import com.afterme.backend.handoverdocument.domain.DocumentVersion;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

public record DocumentVersionHistoryItem(
        Long versionId,
        long versionNo,
        DocumentVersion.Status status,
        String authorName,
        @Schema(description = "Reserved for a version change summary. Currently null.") String description,
        Instant createdAt,
        Instant publishedAt
) {}
