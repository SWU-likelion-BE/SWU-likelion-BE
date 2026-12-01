package com.afterme.backend.handoverdocument;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handoverdocument.domain.DocumentVersion;
import com.afterme.backend.handoverdocument.dto.DocumentVersionHistoryItem;
import com.afterme.backend.handoverdocument.dto.DraftResponse;
import com.afterme.backend.handoverdocument.dto.PatchDraftRequest;
import com.afterme.backend.handoverdocument.dto.DraftSectionInput;
import com.afterme.backend.handoverdocument.service.HandoverDocumentService;
import com.afterme.backend.qa.dto.QaDtos.CreateQuestion;
import com.afterme.backend.qa.dto.QaDtos.SectionOption;
import com.afterme.backend.qa.service.QaAttachmentService;
import com.afterme.backend.qa.service.QaService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class HandoverDocumentIntegrationTest {
    @Autowired HandoverDocumentService documents;
    @Autowired QaService qa;
    @Autowired QaAttachmentService attachments;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    private Long predecessor;
    private Long successor;
    private Long project;
    private Long task;
    private Long confirmation;

    @BeforeEach
    void fixture() {
        predecessor = user();
        successor = user();
        Long organization = insert("insert into organization(owner_id) values (?) returning id", predecessor);
        project = insert("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Handover', 'Role', current_date + 1) returning id
                """, organization);
        participant(organization, predecessor, "MEMBER", "PREDECESSOR");
        participant(organization, successor, "MEMBER", "SUCCESSOR");
        task = insert("""
                insert into handover_task(project_id, title, created_at, updated_at)
                values (?, 'Task', current_timestamp, current_timestamp) returning id
                """, project);
        Long session = insert("""
                insert into interview_session(project_id, task_id, status, created_by, created_at, updated_at)
                values (?, ?, 'CONFIRMED', ?, current_timestamp, current_timestamp) returning id
                """, project, task, predecessor);
        confirmation = insert("""
                insert into interview_confirmation(session_id, confirmed_by, confirmed_at)
                values (?, ?, current_timestamp) returning id
                """, session, predecessor);
    }

    @Test
    void listsNewestVersionsWithoutRenumberingOrExposingDraftsToSuccessors() {
        Long first = generate("document-" + UUID.randomUUID());
        Long second = generate("document-" + UUID.randomUUID());
        Long third = generate("document-" + UUID.randomUUID());
        Long documentId = documents.getDraft(predecessor, project, task, first).documentId();
        assertError(() -> documents.listVersions(successor, project, documentId), ErrorCode.RESOURCE_NOT_FOUND);
        jdbc.update("""
                update handover_document_version set status = 'PUBLISHED', published_at = current_timestamp
                where id in (?, ?)
                """, first, third);
        entityManager.clear();

        assertThat(documents.listVersions(predecessor, project, documentId))
                .extracting(DocumentVersionHistoryItem::versionId)
                .containsExactly(third, second, first);
        var successorHistory = documents.listVersions(successor, project, documentId);
        assertThat(successorHistory).extracting(DocumentVersionHistoryItem::versionId).containsExactly(third, first);
        assertThat(successorHistory).extracting(DocumentVersionHistoryItem::versionNo).containsExactly(3L, 1L);
        assertThat(successorHistory).allSatisfy(version -> {
            assertThat(version.status()).isEqualTo(DocumentVersion.Status.PUBLISHED);
            assertThat(version.authorName()).isEqualTo("Document test user");
            assertThat(version.createdAt()).isNotNull();
            assertThat(version.publishedAt()).isNotNull();
        });
        assertError(() -> documents.listVersions(user(), project, documentId), ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void retriesReturnOriginalVersionAndRegenerationCreatesNewVersion() {
        String jobId = "document-" + UUID.randomUUID();
        Long first = generate(jobId);
        entityManager.flush();
        entityManager.clear();

        Long regenerated = generate("document-" + UUID.randomUUID());
        assertThat(regenerated).isNotEqualTo(first);
        assertThat(generate(jobId)).isEqualTo(first);

        DraftResponse original = documents.getDraft(predecessor, project, task, first);
        DraftResponse next = documents.getDraft(predecessor, project, task, regenerated);
        assertThat(original.documentId()).isEqualTo(next.documentId());
        assertThat(original.sections()).extracting(DraftResponse.Section::title)
                .containsExactly("First", "Second", "Third");
    }

    @Test
    void savesReorderedSectionsAndRejectsStaleRevision() {
        Long id = generate("document-" + UUID.randomUUID());
        entityManager.flush();
        entityManager.clear();
        DraftResponse draft = documents.getDraft(predecessor, project, task, id);
        Long first = draft.sections().get(0).sectionId();
        Long second = draft.sections().get(1).sectionId();
        var request = new PatchDraftRequest(draft.revision(), "Edited", List.of(
                new PatchDraftRequest.Section(second, "PROCEDURE", "Second", "Updated", 0, List.of()),
                new PatchDraftRequest.Section(first, "PROCEDURE", "First", "", 1, List.of()),
                new PatchDraftRequest.Section(null, "PROCEDURE", "New", "Body", 2, List.of())
        ));

        var saved = documents.patchDraft(predecessor, project, draft.documentId(), id, request);
        jdbc.execute("set constraints all immediate");
        entityManager.clear();

        assertThat(saved.resourceVersion()).isEqualTo(1);
        assertThat(saved.sections()).extracting(com.afterme.backend.handoverdocument.dto.DocumentVersionResponse.Section::title)
                .containsExactly("Second", "First", "New");
        assertThat(saved.sections().get(0).id()).isEqualTo(second);
        assertThat(saved.sections().get(1).id()).isEqualTo(first);
        assertThat(saved.sections().get(2).id()).isNotNull();
        assertThat(documents.getDraft(predecessor, project, task, id).revision()).isEqualTo(saved.resourceVersion());
        assertError(() -> documents.patchDraft(predecessor, project, draft.documentId(), id, request), ErrorCode.CONFLICT);
    }

    @Test
    void successorCannotReadOrEditDraft() {
        Long id = generate("document-" + UUID.randomUUID());
        assertError(() -> documents.getDraft(successor, project, task, id), ErrorCode.FORBIDDEN);
        var draft = documents.getDraft(predecessor, project, task, id);
        assertError(() -> documents.patchDraft(successor, project, draft.documentId(), id,
                new PatchDraftRequest(0L, "Edited", List.of())), ErrorCode.FORBIDDEN);
    }

    @Test
    void copiesPublishedSourcesIntoAnEditableDraftWithoutChangingTheBase() {
        Long question = insert("""
                insert into interview_question(session_id,type,template_key,topic,content,sequence,required,created_at)
                select session_id,'BASE','fixture','OVERVIEW','Question',1,true,current_timestamp
                from interview_confirmation where id = ? returning id
                """, confirmation);
        Long answer = insert("""
                insert into interview_answer(question_id,author_id,created_at,updated_at)
                values (?,?,current_timestamp,current_timestamp) returning id
                """, question, predecessor);
        Long confirmed = answerRevision(answer, 1);
        Long unconfirmed = answerRevision(answer, 2);
        jdbc.update("insert into interview_confirmation_item(confirmation_id,answer_revision_id) values (?,?)",
                confirmation, confirmed);

        Long versionId = documents.createDraftFromGeneration(task, confirmation, List.of(
                new DraftSectionInput("PROCEDURE", "First", "Draft", List.of(confirmed))),
                "document-" + UUID.randomUUID(), predecessor);
        DraftResponse draft = documents.getDraft(predecessor, project, task, versionId);
        Long sectionId = draft.sections().get(0).sectionId();
        assertThat(draft.sections().get(0).sourceAnswerRevisionIds()).containsExactly(confirmed);

        var request = new PatchDraftRequest(0L, null, List.of(new PatchDraftRequest.Section(
                sectionId, "PROCEDURE", null, "Edited", 0, List.of(confirmed))));
        var saved = documents.patchDraft(predecessor, project, draft.documentId(), versionId, request);
        assertThat(saved.createdBy()).isEqualTo(predecessor);
        assertThat(saved.resourceVersion()).isEqualTo(1);
        entityManager.clear();
        var reloaded = documents.getDraft(predecessor, project, task, versionId).sections().get(0);
        assertThat(reloaded.sourceAnswerRevisionIds()).containsExactly(confirmed);

        jdbc.update("update handover_document_version set status = 'PUBLISHED' where id = ?", versionId);
        entityManager.clear();

        var copy = documents.createRevisionDraft(predecessor, project, draft.documentId(), versionId);
        assertThat(copy.status()).isEqualTo("DRAFT");
        assertThat(copy.versionId()).isNotEqualTo(versionId);
        assertThat(copy.versionNo()).isEqualTo(2);
        assertThat(copy.resourceVersion()).isZero();
        assertThat(copy.createdBy()).isEqualTo(predecessor);
        assertThat(documents.getDraft(predecessor, project, task, copy.versionId()).confirmationId()).isNull();
        var copied = copy.sections().get(0);
        assertThat(copied.id()).isNotEqualTo(sectionId);
        assertThat(copied.content()).isEqualTo("Edited");
        assertThat(copied.sourceAnswerRevisionIds()).containsExactly(confirmed);

        var change = new PatchDraftRequest(0L, null, List.of(new PatchDraftRequest.Section(
                copied.id(), "PROCEDURE", null, "Copy edited", 0, List.of(confirmed))));
        documents.patchDraft(predecessor, project, draft.documentId(), copy.versionId(), change);
        assertThat(jdbc.queryForObject("select content from handover_document_section where id = ?",
                String.class, sectionId)).isEqualTo("Edited");

        assertError(() -> documents.patchDraft(predecessor, project, draft.documentId(), copy.versionId(), change),
                ErrorCode.CONFLICT);
        var invalid = new PatchDraftRequest(1L, null, List.of(new PatchDraftRequest.Section(
                copied.id(), "PROCEDURE", null, "Edited", 0, List.of(unconfirmed))));
        assertError(() -> documents.patchDraft(predecessor, project, draft.documentId(), copy.versionId(), invalid),
                ErrorCode.INVALID_INPUT);
        assertError(() -> documents.createRevisionDraft(predecessor, project, draft.documentId(), copy.versionId()),
                ErrorCode.CONFLICT);
        assertError(() -> documents.createRevisionDraft(successor, project, draft.documentId(), versionId),
                ErrorCode.FORBIDDEN);
    }

    @Test
    void rejectsAnUnrecognizedTypeOnGenerationAndDraftEdits() {
        Long versionId = generate("document-" + UUID.randomUUID());
        DraftResponse draft = documents.getDraft(predecessor, project, task, versionId);
        Long sectionId = draft.sections().get(0).sectionId();

        assertError(() -> documents.createDraftFromGeneration(task, confirmation, List.of(
                        new DraftSectionInput("UNKNOWN", "Section", "Body")),
                "document-" + UUID.randomUUID(), predecessor), ErrorCode.INVALID_INPUT);
        var patch = new PatchDraftRequest(0L, null, List.of(new PatchDraftRequest.Section(
                sectionId, "UNKNOWN", null, "Body", 0, List.of())));
        assertError(() -> documents.patchDraft(predecessor, project, draft.documentId(), versionId, patch),
                ErrorCode.INVALID_INPUT);
    }

    @Test
    void listsPublishedDocumentsAndRecordsReadsPerUserAndVersion() {
        Long publishedId = generate("document-" + UUID.randomUUID());
        DraftResponse base = documents.getDraft(predecessor, project, task, publishedId);
        Long draftId = generate("document-" + UUID.randomUUID());
        entityManager.flush();
        assertThat(documents.list(successor, project, 0, 1).items()).isEmpty();
        assertThat(documents.list(predecessor, project, 0, 1).items()).singleElement()
                .satisfies(item -> assertThat(item.publishedVersionId()).isNull());

        jdbc.update("update handover_document_version set status = 'PUBLISHED' where id = ?", publishedId);
        entityManager.clear();
        var list = documents.list(successor, project, 0, 1);
        assertThat(list.totalElements()).isEqualTo(1);
        assertThat(list.items()).singleElement()
                .satisfies(item -> assertThat(item.publishedVersionId()).isEqualTo(publishedId));
        assertThat(documents.getVersion(successor, project, base.documentId(), publishedId).status())
                .isEqualTo("PUBLISHED");

        var first = documents.recordRead(successor, project, base.documentId(), publishedId);
        assertThat(first.acknowledgedAt()).isNull();
        var next = documents.recordRead(successor, project, base.documentId(), publishedId);
        assertThat(next.firstReadAt()).isEqualTo(first.firstReadAt());
        assertThat(next.lastReadAt()).isAfterOrEqualTo(first.lastReadAt());
        assertThat(next.acknowledgedAt()).isNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from handover_document_version_read where version_id = ? and user_id = ?",
                Long.class, publishedId, successor)).isEqualTo(1);

        assertError(() -> documents.getVersion(successor, project, base.documentId(), draftId),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> documents.recordRead(successor, project, base.documentId(), draftId),
                ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> documents.recordRead(predecessor, project, base.documentId(), publishedId),
                ErrorCode.FORBIDDEN);
    }

    private Long answerRevision(Long answer, int revision) {
        return insert("""
                insert into answer_revision(answer_id,revision_no,raw_text,created_by,created_at)
                values (?,?,'Answer',?,current_timestamp) returning id
                """, answer, revision, predecessor);
    }

    @Test
    void publishedSectionsSupportQuestionsAndAttachmentsAcrossDocumentVersions() throws Exception {
        Long firstVersion = generate("document-" + UUID.randomUUID());
        DraftResponse first = documents.getDraft(predecessor, project, task, firstVersion);
        assertThat(qa.listSections(successor, project)).isEmpty();

        var publication = documents.publish(predecessor, project, first.documentId(), firstVersion, first.revision());
        assertThat(documents.publish(predecessor, project, first.documentId(), firstVersion, first.revision()))
                .isEqualTo(publication);
        List<SectionOption> options = qa.listSections(successor, project);
        assertThat(options).extracting(SectionOption::displayOrder).containsExactly(1, 2, 3);
        var question = qa.create(successor, project, new CreateQuestion(options.get(1).sectionId(), "Question"));
        assertThat(question.sectionTitle()).isEqualTo("Second");

        byte[] bytes = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
        var attachment = attachments.upload(successor, project, question.threadId(),
                new MockMultipartFile("file", "notes.pdf", "application/octet-stream", bytes));

        Long secondVersion = generate("document-" + UUID.randomUUID());
        DraftResponse second = documents.getDraft(predecessor, project, task, secondVersion);
        documents.publish(predecessor, project, second.documentId(), secondVersion, second.revision());
        entityManager.flush();
        entityManager.clear();

        assertThat(qa.listSections(successor, project)).extracting(SectionOption::versionId)
                .containsOnly(secondVersion);
        var detail = qa.detail(predecessor, project, question.threadId());
        assertThat(detail.question().versionId()).isEqualTo(firstVersion);
        assertThat(detail.question().sectionDisplayOrder()).isEqualTo(2);
        assertThat(detail.sectionContent()).isEqualTo("Two");
        assertThat(detail.attachments()).containsExactly(attachment);
        assertThat(attachments.download(predecessor, project, question.threadId(), attachment.attachmentId())
                .getContent()).isEqualTo(bytes);
        attachments.delete(successor, project, question.threadId(), attachment.attachmentId());
        assertThat(qa.detail(predecessor, project, question.threadId()).attachments()).isEmpty();
    }

    private Long generate(String jobId) {
        return documents.createDraftFromGeneration(task, confirmation, List.of(
                new DraftSectionInput("PROCEDURE", "First", "One"),
                new DraftSectionInput("PROCEDURE", "Second", "Two"),
                new DraftSectionInput("PROCEDURE", "Third", "Three")
        ), jobId, predecessor);
    }

    private Long user() {
        return insert("""
                insert into app_user(email, password_hash, name, created_at, updated_at)
                values (?, 'test-hash', 'Document test user', current_timestamp, current_timestamp) returning id
                """, UUID.randomUUID() + "@example.test");
    }

    private void participant(Long organization, Long user, String organizationRole, String role) {
        Long member = insert("""
                insert into organization_member(organization_id, user_id, organization_role, status)
                values (?, ?, ?, 'ACTIVE') returning id
                """, organization, user, organizationRole);
        jdbc.update("insert into project_participant(project_id, member_id, role) values (?, ?, ?)",
                project, member, role);
    }

    private Long insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(code));
    }
}
