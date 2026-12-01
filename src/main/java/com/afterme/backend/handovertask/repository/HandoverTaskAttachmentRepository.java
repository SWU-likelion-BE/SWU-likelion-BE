package com.afterme.backend.handovertask.repository;

import com.afterme.backend.handovertask.domain.HandoverTaskAttachment;
import com.afterme.backend.handovertask.dto.HandoverTaskAttachmentResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface HandoverTaskAttachmentRepository extends JpaRepository<HandoverTaskAttachment, Long> {
    String METADATA = """
            select new com.afterme.backend.handovertask.dto.HandoverTaskAttachmentResponse(
                a.id, a.originalFilename, a.contentType, a.sizeBytes, a.createdAt)
            from HandoverTaskAttachment a
            """;

    String PUBLISHED_LINK = """
            exists (
                select section.id
                from DocumentSection section join section.attachmentIds linkedId
                where linkedId = a.id and section.version.document.taskId = a.taskId
                  and section.version.status = 'PUBLISHED'
            )
            """;

    @Query(METADATA + "where a.taskId = :taskId and (:includeUnpublished = true or " + PUBLISHED_LINK + ") order by a.id")
    List<HandoverTaskAttachmentResponse> listMetadata(Long taskId, boolean includeUnpublished);

    @Query(METADATA + "where a.taskId = :taskId and a.id in :ids")
    List<HandoverTaskAttachmentResponse> listMetadataByIds(Long taskId, Set<Long> ids);

    @Query("select a from HandoverTaskAttachment a where a.id = :id and a.taskId = :taskId "
            + "and (:includeUnpublished = true or " + PUBLISHED_LINK + ")")
    Optional<HandoverTaskAttachment> findVisible(Long id, Long taskId, boolean includeUnpublished);

    @Query("select count(a) > 0 from HandoverTaskAttachment a where a.id = :id and a.taskId = :taskId and "
            + PUBLISHED_LINK)
    boolean isLinkedToPublishedVersion(Long id, Long taskId);

    @Modifying
    @Query("delete from HandoverTaskAttachment a where a.id = :id and a.taskId = :taskId")
    int deleteFromTask(@Param("id") Long id, @Param("taskId") Long taskId);
}
