package com.afterme.backend.documentgeneration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class DocumentGenerationDtos {
    private DocumentGenerationDtos() {
    }

    public record GenerationRequest(@NotBlank @Size(max = 100) String idempotencyKey) {
    }

    /** @param documentVersionId 성공 시 생성된 DRAFT 버전. 프론트는 이 값으로 초안 화면으로 이동한다. */
    public record GenerationJob(String jobId, String type, Long taskId, Long confirmationId, String status,
                                Long documentVersionId, String errorCode, Instant createdAt) {
    }
}