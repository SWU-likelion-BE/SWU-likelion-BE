package com.afterme.backend.handover.service;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handover.controller.HandoverController;
import com.afterme.backend.handover.domain.ParticipantRole;
import com.afterme.backend.handover.dto.CreateHandoverInvitationRequest;
import com.afterme.backend.handover.dto.CreateHandoverRequest;
import com.afterme.backend.handover.dto.HandoverInvitationListItem;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Locale;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

@SpringBootTest
@Transactional
class HandoverInvitationServiceIntegrationTest {

    @Autowired HandoverInvitationService invitations;
    @Autowired HandoverService handovers;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;

    private Long predecessorId;
    private Long successorId;
    private Long organizationId;
    private Long projectId;
    private CreateHandoverInvitationRequest request;

    @BeforeEach
    void setUp() {
        predecessorId = createUser(UUID.randomUUID() + "@example.test");
        String successorEmail = UUID.randomUUID() + "@example.test";
        successorId = createUser(successorEmail);
        request = new CreateHandoverInvitationRequest("Successor", successorEmail, "Treasurer");

        organizationId = jdbc.queryForObject(
                "INSERT INTO organization (owner_id) VALUES (?) RETURNING id", Long.class, predecessorId);
        Long memberId = jdbc.queryForObject("""
                INSERT INTO organization_member (organization_id, user_id, organization_role, status)
                VALUES (?, ?, 'MEMBER', 'ACTIVE') RETURNING id
                """, Long.class, organizationId, predecessorId);
        var project = handovers.create(predecessorId, new CreateHandoverRequest(
                organizationId.toString(), "Test handover", "Treasurer",
                LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1), List.of(memberId.toString()), "LINKER", null));
        projectId = Long.valueOf(project.id());
    }

    @Test
    void previewsWithoutJoiningAndConsumesCodeOnJoin() {
        String code = invitations.create(predecessorId, projectId, request).code();

        var preview = invitations.preview(successorId, code);
        assertThat(preview.organizationId()).isEqualTo(organizationId.toString());
        assertThat(preview.organizationName()).isEqualTo("LINKER");
        assertThat(preview.projectTitle()).isEqualTo("Test handover");
        assertThat(preview.roleName()).isEqualTo(request.roleName());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM organization_member WHERE organization_id = ? AND user_id = ?",
                Long.class, organizationId, successorId)).isZero();

        assertThat(invitations.join(successorId, code).projectId()).isEqualTo(projectId.toString());
        entityManager.flush();
        entityManager.clear();
        var detail = handovers.findDetail(successorId, projectId);
        assertThat(detail.participants()).anySatisfy(participant -> {
            assertThat(participant.role()).isEqualTo(ParticipantRole.SUCCESSOR);
            assertThat(participant.roleName()).isEqualTo(request.roleName());
        });
        assertError(() -> invitations.create(predecessorId, projectId, request), ErrorCode.ALREADY_JOINED);
        assertThat(detail.minimumCompleteness()).isEqualTo(80);
        assertThat(detail.quizPassingScore()).isEqualTo(70);

        jdbc.update("INSERT INTO completion_criteria (project_id, minimum_completeness, quiz_passing_score) VALUES (?, 90, 85)",
                projectId);
        var configuredDetail = handovers.findDetail(successorId, projectId);
        assertThat(configuredDetail.minimumCompleteness()).isEqualTo(90);
        assertThat(configuredDetail.quizPassingScore()).isEqualTo(85);
        assertError(() -> invitations.join(successorId, code), ErrorCode.ALREADY_JOINED);
    }

    @Test
    void listsInvitationsOnlyForThePredecessorAndAllowsAnOmittedName() {
        assertThat(invitations.findAll(predecessorId, projectId)).isEmpty();
        var invitation = invitations.create(predecessorId, projectId,
                new CreateHandoverInvitationRequest(null, request.email(), request.roleName()));
        String code = invitation.code();

        assertThat(invitations.findAll(predecessorId, projectId)).containsExactly(
                new HandoverInvitationListItem(code, request.email(), null, request.roleName(),
                        HandoverInvitationListItem.Status.PENDING, invitation.expiresAt().minus(Duration.ofDays(7)), invitation.expiresAt()));
        invitations.join(successorId, code);

        assertError(() -> invitations.findAll(successorId, projectId), ErrorCode.FORBIDDEN);
        assertThat(invitations.findAll(predecessorId, projectId)).containsExactly(
                new HandoverInvitationListItem(code, request.email(), null, request.roleName(),
                        HandoverInvitationListItem.Status.ACCEPTED, invitation.expiresAt().minus(Duration.ofDays(7)), invitation.expiresAt()));
    }

    @Test
    void rejectsUnauthorizedIssuanceAndInvalidParticipation() {
        assertError(() -> invitations.create(successorId, projectId, request), ErrorCode.FORBIDDEN);
        assertError(() -> invitations.preview(successorId, "invalid-code"), ErrorCode.INVALID_INPUT);
        assertError(() -> invitations.join(successorId, "invalid-code"), ErrorCode.INVALID_INPUT);

        String code = invitations.create(predecessorId, projectId, request).code();
        assertError(() -> invitations.preview(predecessorId, code), ErrorCode.FORBIDDEN);
        assertError(() -> invitations.join(predecessorId, code), ErrorCode.FORBIDDEN);
        assertThat(invitations.join(successorId, code).projectId()).isEqualTo(projectId.toString());
    }

    @Test
    void deletionHidesHandoverForBothRolesAndDisablesPendingInvitations() {
        String acceptedCode = invitations.create(predecessorId, projectId, request).code();
        invitations.join(successorId, acceptedCode);
        String pendingEmail = UUID.randomUUID() + "@example.test";
        Long pendingSuccessorId = createUser(pendingEmail);
        String pendingCode = invitations.create(predecessorId, projectId, new CreateHandoverInvitationRequest(
                null, pendingEmail, request.roleName())).code();

        assertError(() -> handovers.delete(successorId, projectId), ErrorCode.FORBIDDEN);
        assertThat(handovers.findDetail(successorId, projectId).id()).isEqualTo(projectId.toString());

        handovers.delete(predecessorId, projectId);
        entityManager.flush();
        entityManager.clear();

        for (Long participantId : List.of(predecessorId, successorId)) {
            assertThat(handovers.findAll(participantId, organizationId, null, 0, 20).items()).isEmpty();
            assertError(() -> handovers.findDetail(participantId, projectId), ErrorCode.RESOURCE_NOT_FOUND);
        }
        assertError(() -> handovers.delete(predecessorId, projectId), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> invitations.findAll(predecessorId, projectId), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> invitations.create(predecessorId, projectId, request), ErrorCode.RESOURCE_NOT_FOUND);
        assertError(() -> invitations.preview(pendingSuccessorId, pendingCode), ErrorCode.HANDOVER_DELETED);
        assertError(() -> invitations.join(pendingSuccessorId, pendingCode), ErrorCode.HANDOVER_DELETED);
        assertThat(jdbc.queryForObject(
                "select count(*) from handover_project where id = ? and deleted_at is not null",
                Long.class, projectId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from handover_invitation where project_id = ?",
                Long.class, projectId)).isEqualTo(2L);
    }

    @Test
    void completedHandoverCannotBeDeletedAndRemainsVisibleToSuccessor() {
        String code = invitations.create(predecessorId, projectId, request).code();
        invitations.join(successorId, code);
        entityManager.flush();
        entityManager.clear();
        jdbc.update("update handover_project set status = 'COMPLETED', completed_at = current_timestamp where id = ?",
                projectId);

        assertError(() -> handovers.delete(predecessorId, projectId), ErrorCode.CONFLICT);
        assertThat(handovers.findDetail(successorId, projectId).status()).isEqualTo("COMPLETED");
    }

    @Test
    void reusesUnexpiredCodeAndReplacesAnExpiredCode() {
        var first = invitations.create(predecessorId, projectId, request);
        var duplicate = invitations.create(predecessorId, projectId, new CreateHandoverInvitationRequest(
                null, request.email().toUpperCase(Locale.ROOT), request.roleName()));
        assertThat(duplicate.code()).isEqualTo(first.code());
        assertThat(duplicate.expiresAt()).isEqualTo(first.expiresAt());
        assertThat(duplicate.reused()).isTrue();

        entityManager.flush();
        entityManager.clear();
        jdbc.update("update handover_invitation set expires_at = current_timestamp - interval '1 day' where code = ?",
                first.code());
        assertError(() -> invitations.preview(successorId, first.code()), ErrorCode.INVITATION_EXPIRED);
        assertError(() -> invitations.join(successorId, first.code()), ErrorCode.INVITATION_EXPIRED);

        var replacement = invitations.create(predecessorId, projectId, request);
        assertThat(replacement.code()).isNotEqualTo(first.code());
        assertThat(replacement.reused()).isFalse();
        assertThat(invitations.findAll(predecessorId, projectId)).extracting(HandoverInvitationListItem::status)
                .containsExactly(HandoverInvitationListItem.Status.PENDING, HandoverInvitationListItem.Status.EXPIRED);
    }

    @Test
    void rejectsIneligibleEmailsAndAllowsAnExistingCodeAfterCompletion() {
        String predecessorEmail = jdbc.queryForObject(
                "select email from app_user where id = ?", String.class, predecessorId);
        assertError(() -> invitations.create(predecessorId, projectId,
                new CreateHandoverInvitationRequest(null, predecessorEmail, request.roleName())),
                ErrorCode.PREDECESSOR_CANNOT_BE_INVITED);

        String code = invitations.create(predecessorId, projectId, request).code();
        entityManager.flush();
        entityManager.clear();
        jdbc.update("update handover_project set status = 'COMPLETED', completed_at = current_timestamp where id = ?",
                projectId);
        assertError(() -> invitations.create(predecessorId, projectId, request), ErrorCode.HANDOVER_COMPLETED);
        assertThat(invitations.join(successorId, code).projectId()).isEqualTo(projectId.toString());
    }

    @Test
    void keepsTheCodeWhenMailFailsAndResendsItOnRetry() {
        JavaMailSender sender = mock(JavaMailSender.class);
        var messages = new java.util.ArrayList<SimpleMailMessage>();
        doThrow(new MailSendException("SMTP unavailable"))
                .doAnswer(call -> {
                    messages.add(call.getArgument(0));
                    return null;
                })
                .when(sender).send(any(SimpleMailMessage.class));
        var beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("mailSender", sender);
        var mailer = new HandoverInvitationMailer(beanFactory.getBeanProvider(JavaMailSender.class),
                "no-reply@example.test", "https://frontend.example.test/invite");
        var controller = new HandoverController(handovers, invitations, mailer);

        var first = controller.createInvitation(predecessorId, projectId, request).getBody().data();
        assertThat(first.emailSent()).isFalse();
        assertThat(first.reused()).isFalse();

        var retry = controller.createInvitation(predecessorId, projectId, request).getBody().data();
        assertThat(retry.emailSent()).isTrue();
        assertThat(retry.reused()).isTrue();
        assertThat(retry.code()).isEqualTo(first.code());
        assertThat(retry.expiresAt()).isEqualTo(first.expiresAt());
        assertThat(messages).singleElement().satisfies(message -> {
            assertThat(message.getTo()).containsExactly(request.email());
            assertThat(message.getText()).contains(first.code(), "https://frontend.example.test/invite?code=" + first.code());
        });
    }

    private void assertError(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(
                BusinessException.class, exception -> assertThat(exception.getErrorCode()).isEqualTo(code));
    }

    private Long createUser(String email) {
        return jdbc.queryForObject("""
                INSERT INTO app_user (email, password_hash, name, created_at, updated_at)
                VALUES (?, 'test-hash', 'Test user', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                RETURNING id
                """, Long.class, email);
    }
}
