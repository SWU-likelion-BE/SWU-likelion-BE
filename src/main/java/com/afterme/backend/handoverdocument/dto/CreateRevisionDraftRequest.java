package com.afterme.backend.handoverdocument.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateRevisionDraftRequest(@NotNull @Positive Long baseVersionId) {}
