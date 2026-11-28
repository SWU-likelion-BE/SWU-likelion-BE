package com.afterme.backend.handoverdocument.dto;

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
            @NotNull List<@NotNull @Valid ChecklistItem> checklistItems
    ) {}

    public record ChecklistItem(@Positive Long id, @NotBlank @Size(max = 255) String label,
                                @NotNull Boolean required) {}
}
