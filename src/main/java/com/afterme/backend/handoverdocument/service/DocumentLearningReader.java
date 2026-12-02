package com.afterme.backend.handoverdocument.service;

import com.afterme.backend.global.exception.*;
import com.afterme.backend.handoverdocument.repository.DocumentVersionRepository;
import com.afterme.backend.handoverdocument.repository.HandoverDocumentRepository;
import com.afterme.backend.interview.service.InterviewProgressReader;
import com.afterme.backend.learning.port.LearningDocumentReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Provides published documents for quiz generation and document evidence for completion readiness. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentLearningReader implements LearningDocumentReader {
    private final DocumentVersionRepository versions;
    private final InterviewProgressReader interviewProgress;
    private final HandoverDocumentRepository documents;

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
    public Evidence evidence(Long projectId, Set<Long> successorIds) {
        var progress = interviewProgress.progress(projectId);
        Map<Long, Long> publishedVersionByTask = new HashMap<>();

        for (var document : documents.findVisibleForProject(projectId, false)) {
            publishedVersionByTask.put(document.getTaskId(), document.getPublishedVersionId());
        }

        int requiredAnswers = 0;
        int answeredRequiredQuestions = 0;
        int missingRequiredTasks = 0;
        Set<Long> requiredVersionIds = new HashSet<>();

        for (var task : progress) {
            requiredAnswers += task.requiredQuestions();
            answeredRequiredQuestions += task.answeredRequiredQuestions();

            Long versionId = publishedVersionByTask.get(task.taskId());
            if (!task.confirmed() || versionId == null) {
                missingRequiredTasks++;
            }
            if (versionId != null) {
                requiredVersionIds.add(versionId);
            }
        }

        return new Evidence(
                true,
                progress.size(),
                missingRequiredTasks,
                requiredAnswers,
                answeredRequiredQuestions,
                requiredVersionIds,
                Set.of(),
                List.of());
    }
}
