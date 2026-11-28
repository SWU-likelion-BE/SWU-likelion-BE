package com.afterme.backend.handoverdocument.dto;

import java.util.List;

public record DocumentListResponse(List<Item> items, int page, int size, long totalElements, int totalPages) {
    public record Item(Long id, Long taskId, Long publishedVersionId, String title) {}
}
