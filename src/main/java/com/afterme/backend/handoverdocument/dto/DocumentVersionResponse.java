package com.afterme.backend.handoverdocument.dto;

import com.afterme.backend.handovertask.dto.HandoverTaskAttachmentResponse;

import java.time.Instant;
import java.util.List;

public record DocumentVersionResponse(Long documentId, Long versionId, long versionNo, String status, String title,
                                      List<Section> sections, long resourceVersion, Instant publishedAt, Long createdBy,
                                      Long taskId) {
    public record Section(Long id, String type, String title, String content, int sortOrder,
                          List<Long> sourceAnswerRevisionIds, List<HandoverTaskAttachmentResponse> attachments) {}
}
