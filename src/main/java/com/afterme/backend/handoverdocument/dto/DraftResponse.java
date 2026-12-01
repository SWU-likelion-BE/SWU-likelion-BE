package com.afterme.backend.handoverdocument.dto;

import com.afterme.backend.handovertask.dto.HandoverTaskAttachmentResponse;

import java.time.Instant;
import java.util.List;

public record DraftResponse(
        Long documentId,
        Long versionId,
        Long taskId,
        Long confirmationId,
        String title,
        long revision,
        Instant updatedAt,
        List<Section> sections
) {
    public record Section(Long sectionId, String type, String title, String content, int position,
                          List<Long> sourceAnswerRevisionIds, List<HandoverTaskAttachmentResponse> attachments) {
    }
}
