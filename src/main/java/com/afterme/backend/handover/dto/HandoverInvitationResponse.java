package com.afterme.backend.handover.dto;

import java.time.Instant;

public record HandoverInvitationResponse(String code, Instant expiresAt, boolean reused, boolean emailSent) {
}
