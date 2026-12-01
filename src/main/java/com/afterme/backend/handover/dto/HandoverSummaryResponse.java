package com.afterme.backend.handover.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record HandoverSummaryResponse(
        String id,
        Long organizationId,
        String title,
        String roleName,
        @Schema(description = "프로젝트 상태. 완료 요청 상태는 완료 API에서 별도로 조회합니다.",
                allowableValues = {"DRAFT", "COMPLETED"}) String status,
        List<String> myRoles,
        LocalDate deadline,
        int dDay,
        boolean overdue,
        int completeness,
        List<HandoverDetailResponse.ParticipantResponse> participants,
        Long resourceVersion,
        int minimumCompleteness,
        int quizPassingScore,
        @Schema(description = "로그인 사용자의 제출 이력 기준. 통과 이력이 하나라도 있으면 PASSED입니다.")
        QuizStatus quizStatus,
        OffsetDateTime createdAt,
        String affiliationName
) {
    public enum QuizStatus { NOT_TAKEN, PASSED, FAILED }
}
