package com.afterme.backend.handoverdocument;

import com.afterme.backend.handoverdocument.service.DocumentLearningReader;
import com.afterme.backend.interview.dto.InterviewDtos.SaveAnswer;
import com.afterme.backend.interview.service.InterviewService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class DocumentLearningReaderIntegrationTest {
    @Autowired DocumentLearningReader reader;
    @Autowired InterviewService interviews;
    @Autowired JdbcTemplate jdbc;

    @Test
    void combinesInterviewProgressWithPublishedVersionsInTheProject() {
        Long predecessor = jdbc.queryForObject("""
                insert into app_user(email, password_hash, name, created_at, updated_at)
                values (?, 'test-hash', 'Predecessor', current_timestamp, current_timestamp) returning id
                """, Long.class, UUID.randomUUID() + "@example.test");
        Long organization = jdbc.queryForObject(
                "insert into organization(owner_id) values (?) returning id", Long.class, predecessor);
        Long project = project(organization);
        Long member = jdbc.queryForObject("""
                insert into organization_member(organization_id, user_id, organization_role, status)
                values (?, ?, 'MEMBER', 'ACTIVE') returning id
                """, Long.class, organization, predecessor);
        jdbc.update("insert into project_participant(project_id, member_id, role) values (?, ?, 'PREDECESSOR')",
                project, member);

        Long confirmedTask = task(project);
        var session = interviews.start(predecessor, project, confirmedTask).session();
        var required = session.questions().stream().filter(question -> question.required()).toList();
        assertThat(required).isNotEmpty();
        for (var question : required) {
            interviews.saveAnswer(predecessor, project, session.sessionId(), question.questionId(),
                    new SaveAnswer("Answer", null));
        }
        interviews.confirm(predecessor, project, session.sessionId());

        Long document = document(confirmedTask);
        Long publishedVersion = version(document, "PUBLISHED");
        version(document, "DRAFT");
        version(document(task(project)), "DRAFT");
        version(document(task(project(organization))), "PUBLISHED");

        var evidence = reader.evidence(project, Set.of());

        assertThat(evidence.available()).isTrue();
        assertThat(evidence.taskCount()).isEqualTo(2);
        assertThat(evidence.missingRequiredTasks()).isEqualTo(1);
        assertThat(evidence.requiredAnswers()).isEqualTo(required.size() * 2);
        assertThat(evidence.answeredRequiredQuestions()).isEqualTo(required.size());
        assertThat(evidence.requiredVersionIds()).containsExactly(publishedVersion);
    }

    private Long project(Long organization) {
        return jdbc.queryForObject("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Evidence project', 'Role', current_date + 1) returning id
                """, Long.class, organization);
    }

    private Long task(Long project) {
        return jdbc.queryForObject("""
                insert into handover_task(project_id, title, created_at, updated_at)
                values (?, 'Task', current_timestamp, current_timestamp) returning id
                """, Long.class, project);
    }

    private Long document(Long task) {
        return jdbc.queryForObject(
                "insert into handover_document(task_id, created_at) values (?, current_timestamp) returning id",
                Long.class, task);
    }

    private Long version(Long document, String status) {
        return jdbc.queryForObject("""
                insert into handover_document_version(document_id, status, title, revision, created_at, updated_at)
                values (?, ?, 'Report', 0, current_timestamp, current_timestamp) returning id
                """, Long.class, document, status);
    }
}
