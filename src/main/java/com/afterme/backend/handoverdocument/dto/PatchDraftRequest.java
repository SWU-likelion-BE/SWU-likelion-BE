package com.afterme.backend.handoverdocument.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record PatchDraftRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Size(max = 255) String title,
        @NotNull List<@NotNull @Valid Section> sections
) {
    public record Section(
            @Positive Long id,
            @NotBlank @Size(max = 255) String type,
            @Size(max = 255) String title,
            @NotNull String content,
            @NotNull @PositiveOrZero Integer sortOrder,
            @NotNull List<@NotNull @Positive Long> sourceAnswerRevisionIds,
            @Schema(description = "같은 업무의 첨부 ID. 생략하면 기존 연결을 유지하고 빈 배열이면 연결을 해제합니다.")
            List<@NotNull @Positive Long> attachmentIds
    ) {
        public Section(Long id, String type, String title, String content, Integer sortOrder,
                       List<Long> sourceAnswerRevisionIds) {
            this(id, type, title, content, sortOrder, sourceAnswerRevisionIds, null);
        }
    }
}
