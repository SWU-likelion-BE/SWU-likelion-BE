package com.afterme.backend.quiz.service;

import com.afterme.backend.ai.client.*;
import com.afterme.backend.ai.job.QuizJobHandler;
import com.afterme.backend.global.exception.*;
import com.afterme.backend.handoverdocument.dto.DraftSectionInput;
import com.afterme.backend.handoverdocument.service.HandoverDocumentService;
import com.afterme.backend.quiz.domain.QuizQuestion.Category;
import com.afterme.backend.quiz.dto.QuizDtos.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/** Real document, quiz, worker and PostgreSQL integration; only the external paid AI call is replaced. */
@SpringBootTest
@Transactional
class FrontendQuizIntegrationTest {
    @Autowired QuizService quiz;
    @Autowired QuizGenerationService generation;
    @Autowired QuizJobHandler handler;
    @Autowired HandoverDocumentService documents;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean OpenAiClient ai;
    Long predecessor, successor, project, version, section, set;
    AtomicInteger generated = new AtomicInteger();

    @BeforeEach void fixture() {
        predecessor = user(); successor = user();
        Long organization = insert("insert into organization(owner_id) values (?) returning id", predecessor);
        project = insert("insert into handover_project(organization_id,title,role_name,dead_line) values (?, 'Frontend quiz','Role',current_date+1) returning id", organization);
        participant(organization, predecessor, "MEMBER", "PREDECESSOR");
        participant(organization, successor, "MEMBER", "SUCCESSOR");
        Long task = insert("insert into handover_task(project_id,title,created_at,updated_at) values (?, 'Task',now(),now()) returning id", project);
        Long session = insert("insert into interview_session(project_id,task_id,status,created_by,created_at,updated_at) values (?,?,'CONFIRMED',?,now(),now()) returning id", project, task, predecessor);
        Long confirmation = insert("insert into interview_confirmation(session_id,confirmed_by,confirmed_at) values (?,?,now()) returning id", session, predecessor);
        version = documents.createDraftFromGeneration(task, confirmation,
                List.of(new DraftSectionInput("PROCEDURE", "Procedure", "Contact the manager when the system fails.")), "doc-" + UUID.randomUUID(), predecessor);
        var draft = documents.getDraft(predecessor, project, task, version);
        documents.publish(predecessor, project, draft.documentId(), version, draft.revision());
        section = draft.sections().get(0).sectionId();
        given(ai.request(any(), any(), any(), any())).willAnswer(invocation -> output());
        var job = generation.request(predecessor, project, new QuizGenerationService.Request(version, "initial"));
        handler.process(id(job.jobId()), 3);
        set = generation.status(predecessor, project, job.jobId()).quizSetId();
    }

    @Test void threeAttemptsUseNewPersistentQuestionsAndKeepAllResults() {
        List<Long> questionIds = new ArrayList<>();
        List<Long> attemptIds = new ArrayList<>();
        for (int n = 1; n <= 3; n++) {
            var started = quiz.start(successor, project, set);
            attemptIds.add(started.attemptId());
            assertThat(started.attemptNo()).isEqualTo(n);
            if (n > 1) {
                assertThat(started.status()).isEqualTo("QUEUED");
                assertThat(quiz.start(successor, project, set).attemptId()).isEqualTo(started.attemptId());
                error(() -> quiz.questions(successor, project, set, started.attemptId()), ErrorCode.QUIZ_GENERATION_PENDING);
                if (n == 3) {
                    assertThat(quiz.history(successor, project, set).remainingAttempts()).isZero();
                    assertThat(quiz.history(successor, project, set).ongoingAttempt().attemptId()).isEqualTo(started.attemptId());
                }
                handler.process(id(started.generationJobId()), 3);
            }
            em.flush(); em.clear();
            var questions = quiz.questions(successor, project, set, started.attemptId());
            var question = questions.questions().get(0);
            assertThat(question.category()).isEqualTo(Category.SITUATIONAL);
            assertThat(questionIds).doesNotContain(question.questionId());
            questionIds.add(question.questionId());
            var result = quiz.submit(successor, project, set, started.attemptId(), new Submission(List.of(new Answer(question.questionId(), 0))));
            assertThat(result.attemptNo()).isEqualTo(n);
            assertThat(result.questions().get(0).category()).isEqualTo(Category.SITUATIONAL);
            assertThat(result.passed()).isTrue();
        }
        em.flush(); em.clear();
        var history = quiz.history(successor, project, set);
        assertThat(history.attempts()).extracting(AttemptSummary::attemptNo).containsExactly(1, 2, 3);
        assertThat(history.attempts()).allSatisfy(a -> { assertThat(a.correctCount()).isEqualTo(1); assertThat(a.totalCount()).isEqualTo(1); });
        assertThat(history.remainingAttempts()).isZero();
        assertThat(history.nextAllowedAt()).isNull();
        error(() -> quiz.start(successor, project, set), ErrorCode.QUIZ_ATTEMPTS_EXHAUSTED);
        assertThat(quiz.result(successor, project, set, attemptIds.get(0)).questions().get(0).questionId()).isEqualTo(questionIds.get(0));
        assertThat(quiz.list(successor, project, 0, 20).items()).singleElement().satisfies(item -> {
            assertThat(item.maxAttempts()).isEqualTo(3);
            assertThat(item.attempts()).extracting(AttemptSummary::attemptNo).containsExactly(3, 2, 1);
        });
        Long privateSet = jdbc.queryForObject("select question_set_id from quiz_attempt where id=?", Long.class, attemptIds.get(1));
        error(() -> quiz.start(successor, project, privateSet), ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test void failedAttemptReportsCooldownAndDoesNotQueueEarlyRetake() {
        var first = quiz.start(successor, project, set);
        Long question = quiz.questions(successor, project, set, first.attemptId()).questions().get(0).questionId();
        var result = quiz.submit(successor, project, set, first.attemptId(), new Submission(List.of(new Answer(question, 1))));
        var history = quiz.history(successor, project, set);
        assertThat(history.attempts()).singleElement().satisfies(a -> assertThat(a.passed()).isFalse());
        assertThat(history.remainingAttempts()).isEqualTo(2);
        assertThat(history.nextAllowedAt()).isEqualTo(result.nextAllowedAt());
        assertThat(quiz.list(successor, project, 0, 20).items().get(0).attempts())
                .singleElement().satisfies(attempt -> assertThat(attempt.nextAllowedAt()).isEqualTo(result.nextAllowedAt()));
        error(() -> quiz.start(successor, project, set), ErrorCode.QUIZ_RETRY_WAIT);
        assertThat(jdbc.queryForObject("select count(*) from quiz_generation_job where project_id=?", Long.class, project)).isEqualTo(1);
        jdbc.update("update quiz_attempt set next_allowed_at=now()-interval '1 second' where id=?", first.attemptId());
        em.flush(); em.clear();
        assertThat(quiz.start(successor, project, set).attemptNo()).isEqualTo(2);
    }

    @Test void generationFailureRetryKeepsAttemptAndRejectsOldAnswerIds() {
        var first = quiz.start(successor, project, set);
        Long oldQuestion = quiz.questions(successor, project, set, first.attemptId()).questions().get(0).questionId();
        quiz.submit(successor, project, set, first.attemptId(), new Submission(List.of(new Answer(oldQuestion, 0))));
        var second = quiz.start(successor, project, set);
        given(ai.request(any(), any(), any(), any())).willThrow(new AiCallException("AI_HTTP_401"));
        handler.process(id(second.generationJobId()), 3);
        error(() -> quiz.questions(successor, project, set, second.attemptId()), ErrorCode.QUIZ_GENERATION_FAILED);
        generation.retry(successor, project, second.generationJobId());
        org.mockito.Mockito.doAnswer(invocation -> output()).when(ai).request(any(), any(), any(), any());
        handler.process(id(second.generationJobId()), 3);
        assertThat(quiz.start(successor, project, set).attemptId()).isEqualTo(second.attemptId());
        error(() -> quiz.submit(successor, project, set, second.attemptId(), new Submission(List.of(new Answer(oldQuestion, 0)))), ErrorCode.INVALID_INPUT);
        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt where quiz_set_id=?", Long.class, set)).isEqualTo(2);
    }

    @Test void historiesAndRetakeJobsAreScopedToCurrentSuccessor() {
        var first = quiz.start(successor, project, set);
        Long question = quiz.questions(successor, project, set, first.attemptId()).questions().get(0).questionId();
        quiz.submit(successor, project, set, first.attemptId(), new Submission(List.of(new Answer(question, 0))));
        var second = quiz.start(successor, project, set);
        Long another = user();
        Long organization = jdbc.queryForObject("select organization_id from handover_project where id=?", Long.class, project);
        participant(organization, another, "MEMBER", "SUCCESSOR");
        assertThat(quiz.list(successor, project, 0, 20).items().get(0).attempts())
                .extracting(AttemptSummary::attemptId).containsExactly(first.attemptId());
        assertThat(quiz.list(another, project, 0, 20).items().get(0).attempts()).isEmpty();
        assertThat(quiz.list(predecessor, project, 0, 20).items().get(0).attempts()).isEmpty();
        assertThat(quiz.history(another, project, set).attempts()).isEmpty();
        assertThat(quiz.history(another, project, set).remainingAttempts()).isEqualTo(3);
        error(() -> generation.status(another, project, second.generationJobId()), ErrorCode.FORBIDDEN);
        error(() -> quiz.history(predecessor, project, set), ErrorCode.FORBIDDEN);
        error(() -> quiz.history(successor, project + 1000000, set), ErrorCode.RESOURCE_NOT_FOUND);
    }

    OpenAiClient.Result output() {
        return new OpenAiClient.Result(JsonMapper.shared().readTree("""
                {"questions":[{"stem":"New question %d","options":["Contact manager","Ignore"],"correctOption":0,
                "explanation":"The procedure says to contact the manager.","sectionId":%d,"category":"SITUATIONAL"}]}
                """.formatted(generated.incrementAndGet(), section)), "test-model");
    }
    Long id(String external) { return Long.valueOf(external.substring(5)); }
    Long user() { return insert("insert into app_user(email,password_hash,name,created_at,updated_at) values (?,'hash','Quiz user',now(),now()) returning id", UUID.randomUUID()+"@example.test"); }
    Long insert(String sql, Object... args) { return jdbc.queryForObject(sql, Long.class, args); }
    void participant(Long organization, Long user, String orgRole, String role) {
        Long member = insert("insert into organization_member(organization_id,user_id,organization_role,status) values (?,?,?,'ACTIVE') returning id", organization, user, orgRole);
        jdbc.update("insert into project_participant(project_id,member_id,role) values (?,?,?)", project, member, role);
    }
    void error(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
