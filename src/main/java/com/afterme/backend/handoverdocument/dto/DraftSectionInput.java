package com.afterme.backend.handoverdocument.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.util.List;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DraftSectionInput(
        @NotBlank @Size(max = 255) String type,
        @NotBlank @Size(max = 255) String title,
        @NotNull String content,
        @NotNull List<@NotNull @Positive Long> sourceAnswerRevisionIds
) {
    public DraftSectionInput(String type, String title, String content) {
        this(type, title, content, List.of());
    }
}
