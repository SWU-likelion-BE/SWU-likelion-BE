package com.afterme.backend.interview.service;

import com.afterme.backend.interview.dto.InterviewDtos.QuestionView;
import com.afterme.backend.interview.dto.InterviewDtos.SaveAnswer;
import com.afterme.backend.interview.service.InterviewProgressReader.TaskProgress;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class InterviewProgressReaderIntegrationTest {

    @Autowired InterviewProgressReader reader;
    @Autowired InterviewService interviews;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    Long predecessor, organization, project, notStarted, started;
    int templateRequired;

    @BeforeEach
    void fixture() {
        predecessor = jdbc.queryForObject("""
                insert into app_user(email, password_hash, name, created_at, updated_at)
                values (?, 'test-hash', 'Predecessor', current_timestamp, current_timestamp) returning id
                """, Long.class, UUID.randomUUID() + "@example.test");
        organization = jdbc.queryForObject("insert into organization(owner_id) values (?) returning id", Long.class, predecessor);
        project = project();
        Long member = jdbc.queryForObject("""
                insert into organization_member(organization_id, user_id, organization_role, status)
                values (?, ?, 'MEMBER', 'ACTIVE') returning id
                """, Long.class, organization, predecessor);
        jdbc.update("insert into project_participant(project_id, member_id, role) values (?, ?, 'PREDECESSOR')", project, member);
        notStarted = task(project);
        started = task(project);
        templateRequired = jdbc.queryForObject(
                "select count(*) from interview_question_template where active and required", Integer.class);
    }

    @Test
    void notStartedTaskUsesTemplateCount() {
        assertThat(progressOf(notStarted)).isEqualTo(new TaskProgress(notStarted, templateRequired, 0, false));
    }

    @Test
    void countsAnsweredRequiredQuestionsAndConfirmation() {
        Long sessionId = interviews.start(predecessor, project, started).session().sessionId();
        var required = required(sessionId);
        answer(sessionId, required.subList(0, 2));
        assertThat(progressOf(started)).isEqualTo(new TaskProgress(started, templateRequired, 2, false));

        answer(sessionId, required.subList(2, required.size()));
        interviews.confirm(predecessor, project, sessionId);
        assertThat(progressOf(started)).isEqualTo(new TaskProgress(started, templateRequired, templateRequired, true));
    }

    @Test
    void editingAfterConfirmationIsNotConfirmed() {
        Long sessionId = interviews.start(predecessor, project, started).session().sessionId();
        var required = required(sessionId);
        answer(sessionId, required);
        interviews.confirm(predecessor, project, sessionId);

        interviews.saveAnswer(predecessor, project, sessionId, required.get(0).questionId(), new SaveAnswer("수정", null));

        assertThat(progressOf(started).confirmed()).isFalse();
    }

    @Test
    void followUpQuestionsAreNotRequired() {
        Long sessionId = interviews.start(predecessor, project, started).session().sessionId();
        Long parent = required(sessionId).get(0).questionId();
        em.flush();
        jdbc.update("""
                insert into interview_question(session_id, type, topic, content, parent_question_id, sequence, required, created_at)
                values (?, 'FOLLOW_UP', 'OVERVIEW', '추가 질문', ?, 100, false, current_timestamp)
                """, sessionId, parent);

        assertThat(progressOf(started).requiredQuestions()).isEqualTo(templateRequired);
    }

    @Test
    void onlyTasksOfRequestedProjectInIdOrder() {
        task(project());

        assertThat(reader.progress(project)).extracting(TaskProgress::taskId).containsExactly(notStarted, started);
    }

    private TaskProgress progressOf(Long taskId) {
        em.flush();
        return reader.progress(project).stream().filter(p -> p.taskId().equals(taskId)).findFirst().orElseThrow();
    }

    private List<QuestionView> required(Long sessionId) {
        return interviews.get(predecessor, project, sessionId).questions().stream().filter(QuestionView::required).toList();
    }

    private void answer(Long sessionId, List<QuestionView> targets) {
        targets.forEach(q -> interviews.saveAnswer(predecessor, project, sessionId, q.questionId(),
                new SaveAnswer("답변 " + q.sequence(), null)));
    }

    private Long project() {
        return jdbc.queryForObject("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Progress project', 'Role', current_date + 1) returning id
                """, Long.class, organization);
    }

    private Long task(Long projectId) {
        return jdbc.queryForObject("""
                insert into handover_task(project_id, title, created_at, updated_at)
                values (?, '업무', current_timestamp, current_timestamp) returning id
                """, Long.class, projectId);
    }
}