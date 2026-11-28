package com.afterme.backend.handoverdocument.dto;

import java.time.Instant;
import java.util.List;

public record DocumentVersionResponse(Long documentId, Long versionId, long versionNo, String status, String title,
                                      List<Section> sections, long resourceVersion, Instant publishedAt, Long createdBy) {
    public record Section(Long id, String type, String title, String content, int sortOrder,
                          List<Long> sourceAnswerRevisionIds, List<ChecklistItem> checklistItems) {}

    public record ChecklistItem(Long id, String label, boolean required) {}
}
