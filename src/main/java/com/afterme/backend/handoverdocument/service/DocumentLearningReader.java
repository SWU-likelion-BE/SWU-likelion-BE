package com.afterme.backend.handoverdocument.service;

import com.afterme.backend.global.exception.*;
import com.afterme.backend.handoverdocument.repository.DocumentVersionRepository;
import com.afterme.backend.learning.port.LearningDocumentReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;

/** Published document adapter for quiz generation; checklist and progress are separate pending integrations. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentLearningReader implements LearningDocumentReader {
    private final DocumentVersionRepository versions;

    @Override
    public PublishedVersion requirePublishedVersion(Long projectId, Long versionId) {
        var version = versions.findPublishedForQuiz(projectId, versionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return new PublishedVersion(projectId, version.getDocument().getId(), version.getId(), version.getSections().stream()
                .map(section -> new Section(section.getId(), section.getType(), section.getContent())).toList());
    }

    @Override
    public ChecklistItem requirePublishedChecklistItem(Long projectId, Long documentId, Long versionId, Long itemId) {
        throw new BusinessException(ErrorCode.CONFLICT);
    }

    @Override
    public Evidence evidence(Long projectId, Set<Long> successorIds) { return Evidence.unavailable(); }
}
