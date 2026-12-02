package com.afterme.backend.handoverdocument.repository;

import com.afterme.backend.handoverdocument.domain.HandoverDocument;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HandoverDocumentRepository extends JpaRepository<HandoverDocument, Long> {
    Optional<HandoverDocument> findByTaskId(Long taskId);

    String VISIBLE_DOCUMENTS = """
            from handover_document document
            join handover_task task on task.id = document.task_id
            join lateral (
                select version.id, version.status, version.title
                from handover_document_version version
                where version.document_id = document.id
                  and (version.status = 'PUBLISHED' or :includeDraftOnly)
                order by case when version.status = 'PUBLISHED' then 0 else 1 end,
                         version.updated_at desc, version.id desc
                limit 1
            ) visible on true
            where task.project_id = :projectId
            """;

    @Query(value = """
            select document.id as id, document.task_id as "taskId", visible.title as title,
                   case when visible.status = 'PUBLISHED' then visible.id end as "publishedVersionId"
            """ + VISIBLE_DOCUMENTS + " order by document.id desc",
            countQuery = "select count(*) " + VISIBLE_DOCUMENTS, nativeQuery = true)
    Page<VisibleDocument> findVisible(@Param("projectId") Long projectId,
                                      @Param("includeDraftOnly") boolean includeDraftOnly, Pageable pageable);

    interface VisibleDocument {
        Long getId();
        Long getTaskId();
        Long getPublishedVersionId();
        String getTitle();
    }

    @Query(value = """
            select document.id as id, document.task_id as "taskId",
                   visible.title as title,
                   case when visible.status = 'PUBLISHED' then visible.id end as "publishedVersionId"
            """ + VISIBLE_DOCUMENTS, nativeQuery = true)
    List<VisibleDocument> findVisibleForProject(
            @Param("projectId") Long projectId,
            @Param("includeDraftOnly") boolean includeDraftOnly
    );
}
