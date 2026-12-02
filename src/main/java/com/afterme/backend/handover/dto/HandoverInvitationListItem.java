package com.afterme.backend.handover.dto;

import com.afterme.backend.handover.domain.HandoverInvitation;

import java.time.Instant;

public record HandoverInvitationListItem(
        String code,
        String email,
        String name,
        String roleName,
        Status status,
        Instant createdAt,
        Instant expiresAt
) {
    public static HandoverInvitationListItem from(HandoverInvitation invitation, Instant now) {
        Status status = Status.PENDING;
        if (invitation.isUsed()) {
            status = Status.ACCEPTED;
        } else if (invitation.isExpired(now)) {
            status = Status.EXPIRED;
        }
        return new HandoverInvitationListItem(
                invitation.getCode(),
                invitation.getInviteEmail(),
                invitation.getInviteName(),
                invitation.getInviteRole(),
                status,
                invitation.getCreatedAt(),
                invitation.getExpiresAt()
        );
    }

    public enum Status {
        PENDING,
        ACCEPTED,
        EXPIRED
    }
}
