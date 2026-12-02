package com.afterme.backend.handover.service;

import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.handover.domain.HandoverInvitation;
import com.afterme.backend.handover.domain.HandoverProject;
import com.afterme.backend.handover.domain.ParticipantRole;
import com.afterme.backend.handover.domain.ProjectParticipant;
import com.afterme.backend.handover.dto.CreateHandoverInvitationRequest;
import com.afterme.backend.handover.dto.HandoverInvitationListItem;
import com.afterme.backend.handover.dto.HandoverInvitationPreviewResponse;
import com.afterme.backend.handover.dto.JoinHandoverResponse;
import com.afterme.backend.handover.repository.HandoverInvitationRepository;
import com.afterme.backend.handover.repository.HandoverProjectRepository;
import com.afterme.backend.handover.repository.ProjectParticipantRepository;
import com.afterme.backend.organization.domain.Organization;
import com.afterme.backend.organization.domain.OrganizationMember;
import com.afterme.backend.organization.repository.OrganizationMemberRepository;
import com.afterme.backend.user.domain.User;
import com.afterme.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class HandoverInvitationService {

    private static final Duration INVITATION_VALIDITY = Duration.ofDays(7);

    private final HandoverInvitationRepository invitations;
    private final HandoverProjectRepository projects;
    private final ProjectParticipantRepository participants;
    private final OrganizationMemberRepository members;
    private final UserRepository users;

    @Transactional
    public IssuedInvitation create(Long userId, Long projectId, CreateHandoverInvitationRequest request) {
        HandoverProject project = projects.findByIdForUpdate(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        requirePredecessor(userId, projectId);
        if ("COMPLETED".equals(project.getStatus())) {
            throw new BusinessException(ErrorCode.HANDOVER_COMPLETED);
        }
        String email = request.email().strip();
        var projectParticipants = participants.findParticipantsByProjectId(projectId);
        if (projectParticipants.stream().anyMatch(participant -> hasEmail(participant, email, ParticipantRole.PREDECESSOR))) {
            throw new BusinessException(ErrorCode.PREDECESSOR_CANNOT_BE_INVITED);
        }
        if (projectParticipants.stream().anyMatch(participant -> hasEmail(participant, email, ParticipantRole.SUCCESSOR))) {
            throw new BusinessException(ErrorCode.ALREADY_JOINED);
        }

        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var existing = invitations.findFirstByProject_IdAndInviteEmailIgnoreCaseAndUsedAtIsNullAndExpiresAtAfterOrderByIdDesc(
                projectId, email, now);
        if (existing.isPresent()) {
            var invitation = existing.get();
            return new IssuedInvitation(invitation.getCode(), invitation.getInviteEmail(), invitation.getExpiresAt(), true);
        }

        String name = request.name() == null || request.name().isBlank() ? null : request.name();
        HandoverInvitation invitation = invitations.save(new HandoverInvitation(
                project, name, email, request.roleName(), UUID.randomUUID().toString(),
                now, now.plus(INVITATION_VALIDITY)
        ));
        return new IssuedInvitation(invitation.getCode(), invitation.getInviteEmail(), invitation.getExpiresAt(), false);
    }

    @Transactional(readOnly = true)
    public HandoverInvitationPreviewResponse preview(Long userId, String code) {
        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        String normalizedCode = code.strip();
        HandoverInvitation invitation = invitations.findByCode(normalizedCode)
                .orElseThrow(() -> missingInvitation(normalizedCode, user));
        validateInvitation(invitation, user);

        HandoverProject project = invitation.getProject();
        return new HandoverInvitationPreviewResponse(
                project.getOrganization().getId().toString(), project.getId().toString(),
                project.getTitle(), invitation.getInviteRole(), project.getOrganizationName()
        );
    }

    @Transactional
    public JoinHandoverResponse join(Long userId, String code) {
        // 같은 계정의 동시 참여 요청이 조직 멤버를 중복 생성하지 않도록 잠근다.
        User user = users.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        HandoverInvitation invitation = invitations.findByCodeForUpdate(code.strip())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT));
        HandoverProject project = projects.findByIdForUpdate(invitation.getProject().getId())
                .orElseThrow(() -> missingInvitation(code.strip(), user));
        validateInvitation(invitation, user);

        Organization organization = project.getOrganization();
        if (participants.existsByProject_IdAndMember_User_IdAndRole(
                project.getId(), userId, ParticipantRole.SUCCESSOR)) {
            throw new BusinessException(ErrorCode.ALREADY_JOINED);
        }

        OrganizationMember member = members.findByOrganization_IdAndUser_Id(organization.getId(), userId)
                .orElseGet(() -> members.save(OrganizationMember.activeMember(organization, user)));
        if (!member.isActive()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        participants.save(ProjectParticipant.successor(project, member, invitation.getInviteRole()));
        invitation.markUsed(Instant.now());
        return new JoinHandoverResponse(project.getId().toString());
    }

    @Transactional(readOnly = true)
    public List<HandoverInvitationListItem> findAll(Long userId, Long projectId) {
        projects.findById(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        requirePredecessor(userId, projectId);
        Instant now = Instant.now();
        return invitations.findAllByProject_IdOrderByIdDesc(projectId).stream()
                .map(invitation -> HandoverInvitationListItem.from(invitation, now))
                .toList();
    }

    public record IssuedInvitation(String code, String email, Instant expiresAt, boolean reused) {
    }

    private void requirePredecessor(Long userId, Long projectId) {
        if (!participants.existsByProject_IdAndMember_User_IdAndRole(projectId, userId, ParticipantRole.PREDECESSOR)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private boolean hasEmail(ProjectParticipant participant, String email, ParticipantRole role) {
        return participant.getRole() == role && email.equalsIgnoreCase(participant.getMember().getUser().getEmail());
    }

    private BusinessException missingInvitation(String code, User user) {
        if (!user.isWithdrawn() && invitations.existsForDeletedProject(code, user.getEmail())) {
            return new BusinessException(ErrorCode.HANDOVER_DELETED);
        }
        return new BusinessException(ErrorCode.INVALID_INPUT);
    }

    private void validateInvitation(HandoverInvitation invitation, User user) {
        if (user.isWithdrawn() || !invitation.getInviteEmail().equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (invitation.isUsed()) {
            throw new BusinessException(ErrorCode.ALREADY_JOINED);
        }
        if (invitation.isExpired(Instant.now())) {
            throw new BusinessException(ErrorCode.INVITATION_EXPIRED);
        }
    }
}
