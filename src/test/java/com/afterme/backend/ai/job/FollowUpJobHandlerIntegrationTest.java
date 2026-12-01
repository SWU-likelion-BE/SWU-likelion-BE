package com.afterme.backend.ai.job;

import com.afterme.backend.ai.client.AiCallException;
import com.afterme.backend.ai.client.OpenAiClient;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.interview.dto.InterviewDtos.*;
import com.afterme.backend.interview.service.FollowUpJobService;
import com.afterme.backend.interview.service.InterviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.BDDMockito.willThrow;

@SpringBootTest
@Transactional
class FollowUpJobHandlerIntegrationTest {

    @Autowired FollowUpJobHandler handler;
    @Autowired AiJobRegistry registry;
    @Autowired FollowUpJobService followUps;
    @Autowired InterviewService interviews;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean OpenAiClient openAi;
    Long predecessor, successor, organization, project, sessionId;
    QuestionView first; // 첫 번째 기본 질문 (topic OVERVIEW)

    @BeforeEach
    void fixture() {
        predecessor = user("Predecessor");
        successor = user("Successor");
        organization = jdbc.queryForObject("insert into organization(owner_id) values (?) returning id", Long.class, predecessor);
        project = jdbc.queryForObject("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Follow-up project', 'Role', current_date + 1) returning id
                """, Long.class, organization);
        participant(predecessor, "MEMBER", "PREDECESSOR");
        participant(successor, "MEMBER", "SUCCESSOR");
        Long task = jdbc.queryForObject("""
                insert into handover_task(project_id, title, created_at, updated_at)
                values (?, '회계 보고', current_timestamp, current_timestamp) returning id
                """, Long.class, project);
        sessionId = interviews.start(predecessor, project, task).session().sessionId();
        first = questions().get(0);
        answer(first.questionId(), "보고서를 써서 냅니다.");
    }

    @Test
    void neededDecisionCreatesOptionalFollowUpAtTheEnd() {
        aiSays(true, "보고서는 언제까지 어디에 제출하나요?");
        String jobId = request("key-1", first.questionId());

        handler.process(id(jobId), 3);

        var job = followUps.status(predecessor, project, jobId);
        var followUp = questions().get(questions().size() - 1);
        assertThat(job.status()).isEqualTo("SUCCEEDED");
        assertThat(job.followUpQuestionId()).isEqualTo(followUp.questionId());
        assertThat(followUp.type()).isEqualTo("FOLLOW_UP");
        assertThat(followUp.topic()).isEqualTo(first.topic());
        assertThat(followUp.parentQuestionId()).isEqualTo(first.questionId());
        assertThat(followUp.required()).isFalse();
        assertThat(followUp.content()).isEqualTo("보고서는 언제까지 어디에 제출하나요?");
    }

    @Test
    void notNeededDecisionSucceedsWithoutQuestion() {
        int before = questions().size();
        aiSays(false, "");
        String jobId = request("key-1", first.questionId());

        handler.process(id(jobId), 3);

        assertThat(followUps.status(predecessor, project, jobId).followUpQuestionId()).isNull();
        assertThat(questions()).hasSize(before);
    }

    @Test
    void topicAllowsAtMostTwoFollowUps() {
        aiSays(true, "추가 질문");
        handler.process(id(request("key-1", first.questionId())), 3);
        handler.process(id(request("key-2", first.questionId())), 3);

        assertError(() -> request("key-3", first.questionId()), ErrorCode.CONFLICT);
    }

    @Test
    void activeJobBlocksAnotherRequestAndConfirmation() {
        request("key-1", first.questionId());
        answerAllRequired();

        assertError(() -> request("key-2", first.questionId()), ErrorCode.CONFLICT);
        assertError(() -> interviews.confirm(predecessor, project, sessionId), ErrorCode.CONFLICT);
    }

    @Test
    void sameKeyReturnsSameJobAndUnansweredQuestionIsRejected() {
        String jobId = request("key-1", first.questionId());
        assertThat(request("key-1", first.questionId())).isEqualTo(jobId);

        Long unanswered = questions().get(1).questionId();
        handlerFinishes(jobId);
        assertError(() -> request("key-2", unanswered), ErrorCode.CONFLICT);
    }

    @Test
    void followUpOnConfirmedSessionReopensIt() {
        answerAllRequired();
        interviews.confirm(predecessor, project, sessionId);
        aiSays(true, "예외 상황은 없었나요?");

        handler.process(id(request("key-1", first.questionId())), 3);

        assertThat(interviews.get(predecessor, project, sessionId).status()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void aiInputIncludesEarlierExchangesOfSameTopic() {
        var sameTopic = questions().stream()
                .filter(q -> q.topic().equals(first.topic()) && !q.questionId().equals(first.questionId()))
                .findFirst().orElseThrow();
        answer(sameTopic.questionId(), "매달 25일까지 합니다.");
        aiSays(false, "");

        handler.process(id(request("key-1", first.questionId())), 3);

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(openAi).request(anyString(), userPrompt.capture(), anyString(), any());
        assertThat(userPrompt.getValue()).contains(sameTopic.content(), "매달 25일까지 합니다.");
    }

    @Test
    void temporaryFailureRequeuesAndPermanentFailureFails() {
        given(openAi.request(any(), any(), any(), any())).willThrow(new AiCallException("AI_TIMEOUT"));
        String jobId = request("key-1", first.questionId());
        handler.process(id(jobId), 3);
        assertThat(followUps.status(predecessor, project, jobId).status()).isEqualTo("QUEUED");

        willThrow(new AiCallException("AI_HTTP_401")).given(openAi).request(any(), any(), any(), any());
    }

    @Test
    void sharedJobApiRoutesFollowUpPrefixAndAllowsOnlyPredecessor() {
        given(openAi.request(any(), any(), any(), any())).willThrow(new AiCallException("AI_HTTP_401"));
        String jobId = request("key-1", first.questionId());
        handler.process(id(jobId), 3);

        var retried = (FollowUpJob) registry.find(jobId).retry(predecessor, project, jobId);
        assertThat(retried.status()).isEqualTo("QUEUED");
        assertError(() -> registry.find(jobId).status(successor, project, jobId), ErrorCode.FORBIDDEN);
    }

    private void aiSays(boolean needed, String question) {
        var content = JsonMapper.shared().readTree("""
                {"needed":%b,"question":"%s","reason":"테스트"}
                """.formatted(needed, question));
        given(openAi.request(any(), any(), any(), any())).willReturn(new OpenAiClient.Result(content, "test-model"));
    }

    private void handlerFinishes(String jobId) {
        aiSays(false, "");
        handler.process(id(jobId), 3);
    }

    private String request(String key, Long questionId) {
        return followUps.request(predecessor, project, sessionId, new FollowUpRequest(questionId, key)).jobId();
    }

    private Long id(String jobId) {
        return Long.valueOf(jobId.substring(FollowUpJobService.PREFIX.length()));
    }

    private List<QuestionView> questions() {
        return interviews.get(predecessor, project, sessionId).questions();
    }

    private void answer(Long questionId, String content) {
        interviews.saveAnswer(predecessor, project, sessionId, questionId, new SaveAnswer(content, null));
    }

    private void answerAllRequired() {
        questions().stream().filter(QuestionView::required).filter(q -> q.answer() == null)
                .forEach(q -> answer(q.questionId(), "답변 " + q.sequence()));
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