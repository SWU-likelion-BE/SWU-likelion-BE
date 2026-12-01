package com.afterme.backend.handover.dto;

import com.afterme.backend.handover.domain.HandoverInvitation;

public record HandoverInvitationListItem(
        String code,
        String email,
        String name,
        String roleName,
        Status status
) {
    public static HandoverInvitationListItem from(HandoverInvitation invitation) {
        return new HandoverInvitationListItem(
                invitation.getCode(),
                invitation.getInviteEmail(),
                invitation.getInviteName(),
                invitation.getInviteRole(),
                invitation.isUsed() ? Status.ACCEPTED : Status.PENDING
        );
    }

    public enum Status {
        PENDING,
        ACCEPTED
    }
}
