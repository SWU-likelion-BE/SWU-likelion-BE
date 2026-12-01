package com.afterme.backend.handoverdocument.repository;

import com.afterme.backend.handoverdocument.domain.DocumentVersion;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, Long> {
    @EntityGraph(attributePaths = {"document", "sections"})
    @Query("select v from DocumentVersion v join HandoverTask task on task.id = v.document.taskId "
            + "where v.id = :versionId and task.projectId = :projectId and v.status = 'PUBLISHED'")
    Optional<DocumentVersion> findPublishedForQuiz(@Param("projectId") Long projectId, @Param("versionId") Long versionId);
    Optional<DocumentVersion> findByGenerationJobId(String generationJobId);

    @EntityGraph(attributePaths = {"document", "sections"})
    Optional<DocumentVersion> findByIdAndDocument_TaskId(Long id, Long taskId);

    @EntityGraph(attributePaths = {"document", "sections"})
    Optional<DocumentVersion> findByIdAndDocument_Id(Long id, Long documentId);

    long countByDocument_IdAndIdLessThanEqual(Long documentId, Long versionId);

    @Query(value = """
            select history.id as "versionId", history.version_no as "versionNo", history.status as status,
                   author.name as "authorName", history.created_at as "createdAt", history.published_at as "publishedAt"
            from (
                select version.id, version.created_by, version.created_at, version.published_at, version.status,
                       row_number() over (order by version.id) as version_no
                from handover_document_version version
                where version.document_id = :documentId
            ) history
            left join app_user author on author.id = history.created_by
            where :includeDrafts or history.status = 'PUBLISHED'
            order by history.version_no desc
            """, nativeQuery = true)
    List<VersionHistoryRow> findHistory(@Param("documentId") Long documentId, @Param("includeDrafts") boolean includeDrafts);

    interface VersionHistoryRow {
        Long getVersionId();
        long getVersionNo();
        String getStatus();
        String getAuthorName();
        Instant getCreatedAt();
        Instant getPublishedAt();
    }

    @Modifying(flushAutomatically = true)
    @Query(value = """
            insert into handover_document_version
                (document_id, confirmation_id, generation_job_id, created_by, status, title, revision, created_at, updated_at)
            values (:documentId, :confirmationId, :jobId, :createdBy, 'DRAFT', :title, 0, :now, :now)
            on conflict (generation_job_id) do nothing
            """, nativeQuery = true)
    int insertDraft(@Param("documentId") Long documentId, @Param("confirmationId") Long confirmationId,
                    @Param("jobId") String jobId, @Param("createdBy") Long createdBy, @Param("title") String title, @Param("now") Instant now);
}
