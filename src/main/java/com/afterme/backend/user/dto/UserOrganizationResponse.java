package com.afterme.backend.user.dto;

import com.afterme.backend.organization.domain.OrganizationRole;

public record UserOrganizationResponse(String organizationId, String memberId, OrganizationRole memberRole) {}
