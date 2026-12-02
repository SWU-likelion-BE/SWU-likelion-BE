package com.afterme.backend.notification;

import com.afterme.backend.qa.domain.QaOutboxEvent.Type;
import com.afterme.backend.qa.dto.QaDtos.CreateQuestion;
import com.afterme.backend.qa.dto.QaDtos.CreateReply;
import com.afterme.backend.qa.dto.QaDtos.EditReply;
import com.afterme.backend.qa.port.PublishedSectionReader;
import com.afterme.backend.qa.port.PublishedSectionReader.SectionReference;
import com.afterme.backend.qa.service.QaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "notification.worker.enabled=false")
@AutoConfigureMockMvc
@Transactional
class QaNotificationIntegrationTest {
    @Autowired QaService qa;
    @Autowired QaNotificationRepository notifications;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean PublishedSectionReader sections;

    @Test
    void routesEventsOnceAndOnlyTheRecipientCanMarkThemRead() throws Exception {
        Long predecessor = createUser();
        Long otherPredecessor = createUser();
        Long withdrawnPredecessor = createUser();
        Long successor = createUser();
        Long organization = insert("insert into organization(owner_id) values (?) returning id", predecessor);
        Long project = insert("""
                insert into handover_project(organization_id, title, role_name, dead_line)
                values (?, 'Handover', 'Role', current_date + 1) returning id
                """, organization);
        addParticipant(organization, project, predecessor, "PREDECESSOR");
        addParticipant(organization, project, otherPredecessor, "PREDECESSOR");
        addParticipant(organization, project, withdrawnPredecessor, "PREDECESSOR");
        jdbc.update("update app_user set withdrawn_at = current_timestamp where id = ?", withdrawnPredecessor);
        addParticipant(organization, project, successor, "SUCCESSOR");
        given(sections.requirePublishedSection(project, 456L)).willReturn(new SectionReference(project, 123L, 456L));

        var question = qa.create(successor, project, new CreateQuestion(456L, "Question", "Title"));
        var reply = qa.reply(predecessor, project, question.threadId(), new CreateReply(1, "Answer"));

        assertThat(notifications.publishPending()).isEqualTo(2);
        assertThat(notifications.publishPending()).isZero();
        jdbc.update("update qa_outbox_event set processed_at = null where thread_id = ?", question.threadId());
        assertThat(notifications.publishPending()).isEqualTo(2);

        assertThat(notifications.findInbox(withdrawnPredecessor, 0, 20)).isEmpty();
        assertThat(notifications.findInbox(otherPredecessor, 0, 20)).singleElement()
                .satisfies(notification -> assertThat(notification.type()).isEqualTo(Type.QUESTION_CREATED));
        assertThat(notifications.findInbox(predecessor, 0, 20)).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(Type.QUESTION_CREATED);
            assertThat(notification.projectId()).isEqualTo(project);
            assertThat(notification.threadId()).isEqualTo(question.threadId());
            assertThat(notification.replyId()).isNull();
        });
        Long notificationId = notifications.findInbox(successor, 0, 20).get(0).id();
        var recipientToken = jwt().jwt(token -> token.subject(successor.toString()));
        mvc.perform(get("/api/notifications").with(recipientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].message").isNotEmpty());
        mvc.perform(get("/api/notifications/{id}", notificationId).with(recipientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.target.threadId").value(question.threadId().intValue()));
        mvc.perform(get("/api/notifications/{id}", notificationId)
                        .with(jwt().jwt(token -> token.subject(predecessor.toString()))))
                .andExpect(status().isNotFound());

        assertThat(notifications.findInbox(successor, 0, 20)).singleElement().satisfies(notification -> {
            assertThat(notification.type()).isEqualTo(Type.ANSWER_CREATED);
            assertThat(notification.replyId()).isEqualTo(reply.replyId());
            assertThat(notification.readAt()).isNull();
            assertThat(notification.message()).isNotBlank();
            assertThat(notification.target().threadId()).isEqualTo(question.threadId());
            assertThat(notifications.findByRecipientAndId(predecessor, notification.id())).isEmpty();
            assertThat(notifications.findByRecipientAndId(successor, notification.id())).contains(notification);
            assertThat(notifications.markRead(predecessor, notification.id())).isEmpty();
            assertThat(notifications.markRead(successor, notification.id())).hasValueSatisfying(read -> {
                assertThat(read.readAt()).isNotNull();
                assertThat(notifications.markRead(successor, notification.id())).contains(read);
            });
        });
        qa.editReply(predecessor, project, question.threadId(), reply.replyId(), new EditReply("Updated answer"));
        qa.editReply(predecessor, project, question.threadId(), reply.replyId(), new EditReply(" Updated answer "));
        qa.editReply(predecessor, project, question.threadId(), reply.replyId(), new EditReply("Answer"));

        assertThat(notifications.publishPending()).isEqualTo(2);
        assertThat(notifications.publishPending()).isZero();
        assertThat(notifications.findInbox(predecessor, 0, 20)).hasSize(1);
        assertThat(notifications.findInbox(successor, 0, 20)).hasSize(3)
                .filteredOn(notification -> notification.type() == Type.ANSWER_UPDATED)
                .hasSize(2)
                .allSatisfy(notification -> {
                    assertThat(notification.replyId()).isEqualTo(reply.replyId());
                    assertThat(notification.target().threadId()).isEqualTo(question.threadId());
                    assertThat(notification.message()).isEqualTo("인수인계 질문의 답변이 수정되었습니다.");
                });

    }

    private Long createUser() {
        return insert("""
                insert into app_user(email, password_hash, name, created_at, updated_at)
                values (?, 'test-hash', 'Test User', current_timestamp, current_timestamp) returning id
                """, UUID.randomUUID() + "@example.test");
    }

    private void addParticipant(Long organization, Long project, Long user, String role) {
        Long member = insert("""
                insert into organization_member(organization_id, user_id, organization_role, status)
                values (?, ?, 'MEMBER', 'ACTIVE') returning id
                """, organization, user);
        jdbc.update("insert into project_participant(project_id, member_id, role) values (?, ?, ?)", project, member, role);
    }

    private Long insert(String sql, Object... values) {
        return jdbc.queryForObject(sql, Long.class, values);
    }
}
