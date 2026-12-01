package com.afterme.backend.handover.dto;

import jakarta.validation.constraints.NotBlank;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record CreateHandoverRequest (
        @NotBlank String organizationId,
        @NotBlank String title,
        @NotBlank String roleName,
        @NotNull LocalDate deadline,
        @Schema(description = "추가 전임자의 조직 멤버 ID. 생략 가능하며 요청자는 자동으로 전임자로 등록됩니다.")
        List<@NotBlank String> predecessorMemberIds,
        @Size(max = 255) String organizationName,
        @Size(max = 255) String affiliationName
){
    public CreateHandoverRequest(String organizationId, String title, String roleName, LocalDate deadline,
                                 List<String> predecessorMemberIds) {
        this(organizationId, title, roleName, deadline, predecessorMemberIds, null, null);
    }

}
