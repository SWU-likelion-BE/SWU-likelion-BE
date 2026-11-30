package com.afterme.backend.handoverdocument.service;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handoverdocument.dto.DocumentListResponse;
import com.afterme.backend.handoverdocument.dto.DocumentReadResponse;
import com.afterme.backend.handoverdocument.repository.DocumentReadRepository;
import com.afterme.backend.handoverdocument.domain.DocumentSection;
import com.afterme.backend.handoverdocument.dto.DocumentVersionResponse;
import com.afterme.backend.handoverdocument.dto.DocumentVersionHistoryItem;
import com.afterme.backend.handoverdocument.dto.PatchDraftRequest;
import com.afterme.backend.interview.domain.InterviewConfirmation;
import com.afterme.backend.handoverdocument.domain.DocumentVersion;
import com.afterme.backend.handoverdocument.domain.HandoverDocument;
import com.afterme.backend.handoverdocument.dto.DraftResponse;
import com.afterme.backend.handoverdocument.dto.DraftSectionInput;
import com.afterme.backend.handoverdocument.dto.PublicationResponse;
import com.afterme.backend.handoverdocument.repository.DocumentVersionRepository;
import com.afterme.backend.handoverdocument.repository.HandoverDocumentRepository;
import com.afterme.backend.handovertask.domain.HandoverTask;
import com.afterme.backend.handovertask.dto.HandoverTaskAttachmentResponse;
import com.afterme.backend.handovertask.repository.HandoverTaskAttachmentRepository;
import com.afterme.backend.handovertask.repository.HandoverTaskRepository;
import com.afterme.backend.interview.repository.InterviewConfirmationRepository;
import com.afterme.backend.interview.repository.InterviewSessionRepository;
import com.afterme.backend.learning.service.LearningAccess;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.afterme.backend.global.exception.ErrorCode.*;
import static com.afterme.backend.handover.domain.ParticipantRole.PREDECESSOR;
import static com.afterme.backend.handover.domain.ParticipantRole.SUCCESSOR;

@Service
@RequiredArgsConstructor
public class HandoverDocumentService {
    private final HandoverDocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final HandoverTaskRepository tasks;
    private final InterviewConfirmationRepository confirmations;
    private final InterviewSessionRepository sessions;
    private final LearningAccess access;
    private final Validator validator;
    private final Clock clock;
    private final HandoverTaskAttachmentRepository attachments;
    private final DocumentReadRepository reads;

    @Transactional
    public Long createDraftFromGeneration(Long taskId, Long confirmationId, List<DraftSectionInput> sections,
                                          String generationJobId, Long requestedBy) {
        if (taskId == null || confirmationId == null || requestedBy == null || generationJobId == null
                || generationJobId.isBlank() || generationJobId.length() > 255) {
            throw error(INVALID_INPUT);
        }

        HandoverTask task = tasks.findById(taskId).orElseThrow(() -> error(RESOURCE_NOT_FOUND));
        access.role(requestedBy, task.getProjectId(), PREDECESSOR);
        var project = access.lock(task.getProjectId());
        var existing = versions.findByGenerationJobId(generationJobId);
        if (existing.isPresent()) {
            return requireSameGeneration(existing.get(), taskId, confirmationId, requestedBy);
        }

        access.mutable(project);
        Set<Long> allowedSources = requireConfirmation(taskId, confirmationId).getRevisionIds();
        if (sections == null || sections.isEmpty() || sections.stream()
                .anyMatch(section -> section == null || !validator.validate(section).isEmpty())) {
            throw error(INVALID_INPUT);
        }

        sections.forEach(section -> validateSources(allowedSources, section.sourceAnswerRevisionIds()));
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        HandoverDocument document = documents.findByTaskId(taskId)
                .orElseGet(() -> documents.save(new HandoverDocument(taskId, now)));
        int inserted = versions.insertDraft(document.getId(), confirmationId, generationJobId, requestedBy, task.getTitle(), now);
        DocumentVersion version = versions.findByGenerationJobId(generationJobId).orElseThrow();
        if (inserted == 0) {
            return requireSameGeneration(version, taskId, confirmationId, requestedBy);
        }

        for (int position = 0; position < sections.size(); position++) {
            DraftSectionInput section = sections.get(position);
            version.addSection(section.type(), section.title(), section.content(), position)
                    .replaceSources(section.sourceAnswerRevisionIds());
        }
        return version.getId();
    }

    @Transactional(readOnly = true)
    public DocumentListResponse list(Long userId, Long projectId, int page, int size) {
        boolean canReadDraft = access.canReadUnpublished(userId, projectId);
        if (page < 0 || size < 1 || size > 100) throw error(INVALID_INPUT);
        var result = documents.findVisible(projectId, canReadDraft, PageRequest.of(page, size));
        return new DocumentListResponse(result.map(document -> new DocumentListResponse.Item(
                document.getId(), document.getTaskId(), document.getPublishedVersionId(), document.getTitle()))
                .getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<DocumentVersionHistoryItem> listVersions(Long userId, Long projectId, Long documentId) {
        boolean includeDrafts = access.canReadUnpublished(userId, projectId);
        documents.findById(documentId)
                .filter(document -> tasks.existsByIdAndProjectId(document.getTaskId(), projectId))
                .orElseThrow(() -> error(RESOURCE_NOT_FOUND));

        var history = versions.findHistory(documentId, includeDrafts);
        if (!includeDrafts && history.isEmpty()) throw error(RESOURCE_NOT_FOUND);
        return history.stream()
                .map(row -> new DocumentVersionHistoryItem(row.getVersionId(), row.getVersionNo(),
                        DocumentVersion.Status.valueOf(row.getStatus()), row.getAuthorName(), null,
                        row.getCreatedAt(), row.getPublishedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentVersionResponse getVersion(Long userId, Long projectId, Long documentId, Long versionId) {
        boolean canReadDraft = access.canReadUnpublished(userId, projectId);
        DocumentVersion version = requireDocumentVersion(projectId, documentId, versionId);
        if (version.getStatus() != DocumentVersion.Status.PUBLISHED && !canReadDraft) {
            throw error(RESOURCE_NOT_FOUND);
        }
        return toVersionResponse(version);
    }

    @Transactional
    public DocumentReadResponse recordRead(Long userId, Long projectId, Long documentId, Long versionId) {
        access.role(userId, projectId, SUCCESSOR);
        access.lock(projectId);
        DocumentVersion version = requireDocumentVersion(projectId, documentId, versionId);
        if (version.getStatus() != DocumentVersion.Status.PUBLISHED) throw error(RESOURCE_NOT_FOUND);
        return reads.record(versionId, userId, clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(readOnly = true)
    public DraftResponse getDraft(Long userId, Long projectId, Long taskId, Long versionId) {
        access.role(userId, projectId, PREDECESSOR);
        return toResponse(requireDraft(projectId, taskId, versionId));
    }

    @Transactional
    public DocumentVersionResponse createRevisionDraft(Long userId, Long projectId, Long documentId,
                                                        Long baseVersionId) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        DocumentVersion base = requireDocumentVersion(projectId, documentId, baseVersionId);
        if (base.getStatus() != DocumentVersion.Status.PUBLISHED) {
            throw error(CONFLICT);
        }

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        return toVersionResponse(versions.saveAndFlush(base.copyAsDraft(userId, now)));
    }

    @Transactional
    public DocumentVersionResponse patchDraft(Long userId, Long projectId, Long documentId, Long versionId,
                                               PatchDraftRequest request) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        DocumentVersion version = requireDocumentVersion(projectId, documentId, versionId);
        if (version.getStatus() != DocumentVersion.Status.DRAFT || version.getRevision() != request.expectedVersion()) {
            throw error(CONFLICT);
        }

        Set<Long> allowedSources = allowedSources(version);
        Set<Long> requestedAttachmentIds = request.sections().stream()
                .map(PatchDraftRequest.Section::attachmentIds)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .collect(Collectors.toSet());
        if (attachmentMetadata(version.getDocument().getTaskId(), requestedAttachmentIds).size()
                != requestedAttachmentIds.size()) {
            throw error(INVALID_INPUT);
        }
        Map<Long, DocumentSection> remaining = new HashMap<>();
        version.getSections().forEach(section -> remaining.put(section.getId(), section));
        Set<Long> seen = new HashSet<>();
        Set<Integer> positions = new HashSet<>();
        for (PatchDraftRequest.Section input : request.sections()) {
            if (!positions.add(input.sortOrder())) throw error(INVALID_INPUT);
            validateSources(allowedSources, input.sourceAnswerRevisionIds());
            DocumentSection section;
            if (input.id() == null) {
                section = version.addSection(input.type(), nonBlankTitle(input.title(), input.type()),
                        input.content(), input.sortOrder());
            } else {
                if (!seen.add(input.id())) throw error(INVALID_INPUT);
                section = remaining.remove(input.id());
                if (section == null) throw error(RESOURCE_NOT_FOUND);
                section.update(input.type(), nonBlankTitle(input.title(), section.getTitle()),
                        input.content(), input.sortOrder());
            }
            section.replaceSources(input.sourceAnswerRevisionIds());
            if (input.attachmentIds() != null) {
                Set<Long> ids = new HashSet<>(input.attachmentIds());
                if (ids.size() != input.attachmentIds().size()) throw error(INVALID_INPUT);
                section.replaceAttachments(ids);
            }
        }

        version.removeSections(remaining.values());
        version.recordEdit(nonBlankTitle(request.title(), version.getTitle()),
                clock.instant().truncatedTo(ChronoUnit.MICROS));
        versions.flush();
        return toVersionResponse(version);
    }

    private DocumentVersion requireDocumentVersion(Long projectId, Long documentId, Long versionId) {
        return versions.findByIdAndDocument_Id(versionId, documentId)
                .filter(candidate -> tasks.existsByIdAndProjectId(candidate.getDocument().getTaskId(), projectId))
                .orElseThrow(() -> error(RESOURCE_NOT_FOUND));
    }

    private Set<Long> allowedSources(DocumentVersion version) {
        if (version.getConfirmationId() != null) {
            return requireConfirmation(version.getDocument().getTaskId(), version.getConfirmationId()).getRevisionIds();
        }
        if (version.getBaseVersionId() == null) return Set.of();

        return versions.findByIdAndDocument_Id(version.getBaseVersionId(), version.getDocument().getId())
                .filter(base -> base.getStatus() == DocumentVersion.Status.PUBLISHED)
                .orElseThrow(() -> error(CONFLICT))
                .getSections().stream()
                .flatMap(section -> section.getSourceAnswerRevisionIds().stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    private String nonBlankTitle(String input, String fallback) {
        if (input == null) return fallback;
        if (input.isBlank()) throw error(INVALID_INPUT);
        return input.strip();
    }

    private InterviewConfirmation requireConfirmation(Long taskId, Long confirmationId) {
        return confirmations.findById(confirmationId)
                .filter(confirmation -> sessions.findById(confirmation.getSessionId())
                        .filter(session -> taskId.equals(session.getTaskId())).isPresent())
                .orElseThrow(() -> error(RESOURCE_NOT_FOUND));
    }

    private void validateSources(Set<Long> allowed, List<Long> sources) {
        if (!allowed.containsAll(sources) || new HashSet<>(sources).size() != sources.size()) {
            throw error(INVALID_INPUT);
        }
    }

    private DocumentVersionResponse toVersionResponse(DocumentVersion version) {
        Long documentId = version.getDocument().getId();
        var metadata = attachmentMetadata(version);
        List<DocumentVersionResponse.Section> sections = version.getSections().stream()
                .sorted(Comparator.comparingInt(DocumentSection::getPosition))
                .map(section -> new DocumentVersionResponse.Section(section.getId(), section.getType(),
                        section.getTitle(), section.getContent(), section.getPosition(), sourceIds(section),
                        sectionAttachments(section, metadata)))
                .toList();
        return new DocumentVersionResponse(documentId, version.getId(),
                versions.countByDocument_IdAndIdLessThanEqual(documentId, version.getId()), version.getStatus().name(),
                version.getTitle(), sections, version.getRevision(),
                version.getStatus() == DocumentVersion.Status.PUBLISHED ? version.getUpdatedAt() : null,
                version.getCreatedBy(), version.getDocument().getTaskId());
    }

    private List<Long> sourceIds(DocumentSection section) {
        return section.getSourceAnswerRevisionIds().stream().sorted().toList();
    }

    private Map<Long, HandoverTaskAttachmentResponse> attachmentMetadata(DocumentVersion version) {
        Set<Long> ids = version.getSections().stream()
                .flatMap(section -> section.getAttachmentIds().stream())
                .collect(Collectors.toSet());
        return attachmentMetadata(version.getDocument().getTaskId(), ids);
    }

    private Map<Long, HandoverTaskAttachmentResponse> attachmentMetadata(Long taskId, Set<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return attachments.listMetadataByIds(taskId, ids).stream()
                .collect(Collectors.toMap(HandoverTaskAttachmentResponse::id, metadata -> metadata));
    }

    private List<HandoverTaskAttachmentResponse> sectionAttachments(
            DocumentSection section, Map<Long, HandoverTaskAttachmentResponse> metadata) {
        return section.getAttachmentIds().stream().sorted().filter(metadata::containsKey).map(metadata::get).toList();
    }

    @Transactional
    public PublicationResponse publish(Long userId, Long projectId, Long documentId, Long versionId,
                                       long expectedVersion) {
        access.role(userId, projectId, PREDECESSOR);
        access.mutable(access.lock(projectId));
        DocumentVersion version = versions.findByIdAndDocument_Id(versionId, documentId)
                .filter(candidate -> tasks.existsByIdAndProjectId(candidate.getDocument().getTaskId(), projectId))
                .orElseThrow(() -> error(RESOURCE_NOT_FOUND));
        if (version.getStatus() == DocumentVersion.Status.PUBLISHED
                && version.getPublishedAt() != null && version.getRevision() - 1 == expectedVersion) {
            return new PublicationResponse(documentId, versionId, version.getPublishedAt(), version.getRevision());
        }
        if (version.getStatus() != DocumentVersion.Status.DRAFT || version.getRevision() != expectedVersion
                || version.getSections().isEmpty()) {
            throw error(CONFLICT);
        }
        version.publish(clock.instant().truncatedTo(ChronoUnit.MICROS));
        return new PublicationResponse(documentId, versionId, version.getPublishedAt(), version.getRevision());
    }

    private DocumentVersion requireDraft(Long projectId, Long taskId, Long versionId) {
        tasks.findByIdAndProjectId(taskId, projectId).orElseThrow(() -> error(RESOURCE_NOT_FOUND));
        DocumentVersion version = versions.findByIdAndDocument_TaskId(versionId, taskId)
                .orElseThrow(() -> error(RESOURCE_NOT_FOUND));
        if (version.getStatus() != DocumentVersion.Status.DRAFT) {
            throw error(CONFLICT);
        }
        return version;
    }

    private Long requireSameGeneration(DocumentVersion version, Long taskId, Long confirmationId, Long requestedBy) {
        if (!taskId.equals(version.getDocument().getTaskId()) || !confirmationId.equals(version.getConfirmationId())
                || (version.getCreatedBy() != null && !requestedBy.equals(version.getCreatedBy()))) {
            throw error(CONFLICT);
        }
        return version.getId();
    }

    private DraftResponse toResponse(DocumentVersion version) {
        var metadata = attachmentMetadata(version);
        List<DraftResponse.Section> sections = version.getSections().stream()
                .sorted(Comparator.comparingInt(DocumentSection::getPosition))
                .map(section -> new DraftResponse.Section(section.getId(), section.getType(),
                        section.getTitle(), section.getContent(), section.getPosition(), sourceIds(section),
                        sectionAttachments(section, metadata)))
                .toList();
        return new DraftResponse(version.getDocument().getId(), version.getId(), version.getDocument().getTaskId(),
                version.getConfirmationId(), version.getTitle(), version.getRevision(), version.getUpdatedAt(), sections);
    }

    private BusinessException error(ErrorCode code) {
        return new BusinessException(code);
    }
}
