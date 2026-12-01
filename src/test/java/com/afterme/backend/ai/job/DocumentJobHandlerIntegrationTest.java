package com.afterme.backend.ai.job;

import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationJob;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationRequest;
import com.afterme.backend.documentgeneration.service.DocumentGenerationService;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.interview.dto.InterviewDtos.QuestionView;
import com.afterme.backend.interview.dto.InterviewDtos.SaveAnswer;
import com.afterme.backend.interview.service.InterviewService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

@SpringBootTest
@Transactional
class DocumentJobHandlerIntegrationTest {

    @Autowired DocumentJobHandler handler;
    @Autowired AiJobRegistry registry;
    @Autowired DocumentGenerationService generations;
    @Autowired InterviewService interviews;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean OpenAiClient openAi;
    Long predecessor, successor, organization, project, task, sessionId;

    @BeforeEach
    void fixture() {
        predecessor = user("Predecessor");
        successor = user("Successor");
        organization = jdbc.queryForObject("insert into organization(owner_id) values (?) returning id", Long.class, predecessor);
        project = jdbc.queryForObject("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Document project', 'Role', current_date + 1) returning id
                """, Long.class, organization);
        participant(predecessor, "MEMBER", "PREDECESSOR");
        participant(successor, "MEMBER", "SUCCESSOR");
        task = jdbc.queryForObject("""
                insert into handover_task(project_id, title, overview, details, created_at, updated_at)
                values (?, '회계 보고', '매달 회계 보고', '학생처 제출', current_timestamp, current_timestamp) returning id
                """, Long.class, project);
        sessionId = interviews.start(predecessor, project, task).session().sessionId();
    }

    @Test
    void validOutputSavesDraftWithFixedTitlesOrderAndSources() {
        confirm();
        Long overview = revisionOf("OVERVIEW"), procedure = revisionOf("PROCEDURE");
        aiReturns("""
                {"sections":[
                  {"type":"PROCEDURE","content":"1. 영수증 수합","sourceAnswerRevisionIds":[%d]},
                  {"type":"OVERVIEW","content":"매달 회계 보고","sourceAnswerRevisionIds":[%d,%d]}]}
                """.formatted(procedure, overview, overview)); // 순서 뒤섞임 + 근거 중복

        String jobId = request("key-1");
        handler.process(id(jobId), 3);

        var job = generations.status(predecessor, project, jobId);
        assertThat(job.status()).isEqualTo("SUCCEEDED");
        em.flush();
        var sections = jdbc.queryForList("""
                select id, type, title from handover_document_section where version_id = ? order by position
                """, job.documentVersionId());
        assertThat(sections).extracting(s -> s.get("type")).containsExactly("OVERVIEW", "PROCEDURE");
        assertThat(sections).extracting(s -> s.get("title")).containsExactly("업무 개요", "주요 업무 절차");
        assertThat(jdbc.queryForList("select answer_revision_id from section_source where section_id = ?",
                Long.class, sections.get(0).get("id"))).containsExactly(overview);
    }

    @Test
    void generationRequiresConfirmedInterview() {
        assertError(() -> request("key-1"), ErrorCode.CONFLICT); // 확정 전

        confirm();
        Long questionId = questions().get(0).questionId();
        interviews.saveAnswer(predecessor, project, sessionId, questionId, new SaveAnswer("확정 후 수정", null));
        assertError(() -> request("key-2"), ErrorCode.CONFLICT); // 수정해서 다시 진행 중
    }

    @Test
    void sameKeyReturnsSameJobAndActiveJobBlocksAnother() {
        confirm();
        String jobId = request("key-1");
        assertThat(request("key-1")).isEqualTo(jobId);
        assertError(() -> request("key-2"), ErrorCode.CONFLICT);
    }

    @Test
    void sourceOutsideConfirmationIsInvalidOutput() {
        confirm();
        aiReturns("""
                {"sections":[{"type":"OVERVIEW","content":"개요","sourceAnswerRevisionIds":[999999]}]}
                """);

        String jobId = request("key-1");
        handler.process(id(jobId), 1);

        var job = generations.status(predecessor, project, jobId);
        assertThat(job.errorCode()).isEqualTo("AI_OUTPUT_INVALID");
        assertThat(job.documentVersionId()).isNull();
    }

    @Test
    void sectionWithoutSourceIsInvalidOutput() {
        confirm();
        aiReturns("""
                {"sections":[{"type":"OVERVIEW","content":"근거 없는 내용","sourceAnswerRevisionIds":[]}]}
                """);

        String jobId = request("key-1");
        handler.process(id(jobId), 1);

        assertThat(generations.status(predecessor, project, jobId).errorCode()).isEqualTo("AI_OUTPUT_INVALID");
    }

    @Test
    void regeneratingCreatesNewDraftVersion() {
        confirm();
        validAi();
        String first = request("key-1");
        handler.process(id(first), 3);
        String second = request("key-2");
        handler.process(id(second), 3);

        assertThat(generations.status(predecessor, project, second).documentVersionId())
                .isNotEqualTo(generations.status(predecessor, project, first).documentVersionId());
    }

    @Test
    void completedProjectFailsWithoutRetry() {
        confirm();
        validAi();
        String jobId = request("key-1");
        em.flush();
        jdbc.update("update handover_project set completed_at = current_timestamp where id = ?", project);
        em.clear();

        handler.process(id(jobId), 3);

        var job = generations.status(predecessor, project, jobId);
        assertThat(job.status()).isEqualTo("FAILED");
        assertThat(job.errorCode()).isEqualTo("DOCUMENT_UNAVAILABLE");
    }

    @Test
    void sharedJobApiRoutesDocumentPrefixAndAllowsOnlyPredecessor() {
        confirm();
        aiReturns("""
                {"sections":[{"type":"OVERVIEW","content":"개요","sourceAnswerRevisionIds":[999999]}]}
                """);
        String jobId = request("key-1");
        handler.process(id(jobId), 1);

        var retried = (GenerationJob) registry.find(jobId).retry(predecessor, project, jobId);
        assertThat(retried.status()).isEqualTo("QUEUED");
        assertError(() -> registry.find(jobId).status(successor, project, jobId), ErrorCode.FORBIDDEN);
    }

    private void confirm() {
        questions().stream().filter(QuestionView::required).filter(q -> q.answer() == null)
                .forEach(q -> interviews.saveAnswer(predecessor, project, sessionId, q.questionId(),
                        new SaveAnswer("답변 " + q.sequence(), null)));
        interviews.confirm(predecessor, project, sessionId);
    }

    /** 확정본 안에서 해당 주제의 첫 답변 버전 ID */
    private Long revisionOf(String topic) {
        em.flush();
        return jdbc.queryForObject("""
                select min(ci.answer_revision_id) from interview_confirmation_item ci
                join answer_revision r on r.id = ci.answer_revision_id
                join interview_answer a on a.id = r.answer_id
                join interview_question q on q.id = a.question_id
                where q.session_id = ? and q.topic = ?
                """, Long.class, sessionId, topic);
    }

    private void validAi() {
        aiReturns("""
                {"sections":[{"type":"OVERVIEW","content":"매달 회계 보고","sourceAnswerRevisionIds":[%d]}]}
                """.formatted(revisionOf("OVERVIEW")));
    }

    private void aiReturns(String json) {
        given(openAi.request(any(), any(), any(), any()))
                .willReturn(new OpenAiClient.Result(JsonMapper.shared().readTree(json), "test-model"));
    }

    private String request(String key) {
        return generations.request(predecessor, project, task, new GenerationRequest(key)).jobId();
    }

    private Long id(String jobId) {
        return Long.valueOf(jobId.substring(DocumentGenerationService.PREFIX.length()));
    }

    private List<QuestionView> questions() {
        return interviews.get(predecessor, project, sessionId).questions();
    }

    private Long user(String name) {
        return jdbc.queryForObject("""
                insert into app_user(email, password_hash, name, created_at, updated_at)
                values (?, 'test-hash', ?, current_timestamp, current_timestamp) returning id
                """, Long.class, UUID.randomUUID() + "@example.test", name);
    }

    private void participant(Long userId, String organizationRole, String role) {
        Long member = jdbc.queryForObject("""
                insert into organization_member(organization_id, user_id, organization_role, status)
                values (?, ?, ?, 'ACTIVE') returning id
                """, Long.class, organization, userId, organizationRole);
        jdbc.update("insert into project_participant(project_id, member_id, role) values (?, ?, ?)", project, member, role);
    }

    private void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }
}