package com.afterme.backend.handover.controller;

import com.afterme.backend.global.response.ApiResponse;
import com.afterme.backend.global.security.LoginUserId;
import com.afterme.backend.handover.dto.*;
import com.afterme.backend.handover.service.HandoverInvitationService;
import com.afterme.backend.handover.service.HandoverInvitationMailer;
import com.afterme.backend.handover.service.HandoverService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/handovers")
@RequiredArgsConstructor
public class HandoverController {

    private final HandoverService handoverService;
    private final HandoverInvitationService invitationService;
    private final HandoverInvitationMailer invitationMailer;

    @GetMapping("/{projectId}/invitations")
    public ResponseEntity<ApiResponse<List<HandoverInvitationListItem>>> getInvitations(
            @LoginUserId Long userId,
            @PathVariable("projectId") Long projectId
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(invitationService.findAll(userId, projectId)));
    }

    @PostMapping("/{projectId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ApiResponse<HandoverInvitationResponse>> createInvitation(
            @LoginUserId Long userId,
            @PathVariable("projectId") Long projectId,
            @Valid @RequestBody CreateHandoverInvitationRequest request
    ) {
        var invitation = invitationService.create(userId, projectId, request);
        boolean emailSent = invitationMailer.send(invitation.email(), invitation.code());
        var response = new HandoverInvitationResponse(
                invitation.code(), invitation.expiresAt(), invitation.reused(), emailSent);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(response));
    }

    //인수인계 생성
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ApiResponse<HandoverProjectResponse>> handover (
            @LoginUserId Long userId,
            @Valid @RequestBody CreateHandoverRequest request
    ){
        HandoverProjectResponse project = handoverService.create(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.of(project));
    }


    //인수인계 목록 조회
    @GetMapping
    public ResponseEntity<ApiResponse<HandoverListResponse>> getHandover (
            @LoginUserId Long userId,
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ){
        HandoverListResponse response = handoverService.findAll(userId, organizationId, status, page, size);
        return ResponseEntity.ok(ApiResponse.of(response));
    }

    //인수인계 상세 조회
    @GetMapping("/{projectId}")
    public ResponseEntity<ApiResponse<HandoverDetailResponse>> getHandoverDetail(
            @LoginUserId Long userId,
            @PathVariable("projectId") Long projectId
    ){
        HandoverDetailResponse response = handoverService.findDetail(userId, projectId);
        return ResponseEntity.ok(ApiResponse.of(response));
    }

    @DeleteMapping("/{projectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> deleteHandover(
            @LoginUserId Long userId,
            @PathVariable("projectId") Long projectId
    ) {
        handoverService.delete(userId, projectId);
        return ResponseEntity.noContent().build();
    }

    //인수인계 마감일 연장
    @PatchMapping("/{projectId}/deadline")
    public ResponseEntity<ApiResponse<HandoverDeadlineExtensionResponse>> extendHandoverDeadline(
            @LoginUserId Long userId,
            @PathVariable("projectId") Long projectId,
            @Valid @RequestBody ExtendHandoverDeadlineRequest request
    ){
        return ResponseEntity.ok(
                ApiResponse.of(handoverService.extendDeadline(userId, projectId, request)
        ));
    }
}
