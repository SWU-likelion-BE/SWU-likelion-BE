package com.afterme.backend.handoverdocument.controller;

import com.afterme.backend.global.response.ApiResponse;
import com.afterme.backend.global.security.LoginUserId;
import com.afterme.backend.handoverdocument.dto.DraftResponse;
import com.afterme.backend.handoverdocument.dto.DocumentListResponse;
import com.afterme.backend.handoverdocument.dto.DocumentReadResponse;
import com.afterme.backend.handoverdocument.dto.CreateRevisionDraftRequest;
import com.afterme.backend.handoverdocument.dto.DocumentVersionResponse;
import com.afterme.backend.handoverdocument.dto.DocumentVersionHistoryItem;
import com.afterme.backend.handoverdocument.dto.PatchDraftRequest;
import com.afterme.backend.handoverdocument.dto.PublicationRequest;
import com.afterme.backend.handoverdocument.dto.PublicationResponse;
import com.afterme.backend.handoverdocument.service.HandoverDocumentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/handovers/{projectId}")
@RequiredArgsConstructor
public class HandoverDocumentController {
    private final HandoverDocumentService service;

    @GetMapping("/documents")
    public ApiResponse<DocumentListResponse> list(
            @LoginUserId Long userId, @PathVariable Long projectId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.of(service.list(userId, projectId, page, size));
    }

    @GetMapping("/documents/{documentId}/versions")
    public ApiResponse<List<DocumentVersionHistoryItem>> listVersions(
            @LoginUserId Long userId, @PathVariable Long projectId, @PathVariable Long documentId) {
        return ApiResponse.of(service.listVersions(userId, projectId, documentId));
    }

    @GetMapping("/documents/{documentId}/versions/{versionId}")
    public ApiResponse<DocumentVersionResponse> getVersion(
            @LoginUserId Long userId, @PathVariable Long projectId,
            @PathVariable Long documentId, @PathVariable Long versionId) {
        return ApiResponse.of(service.getVersion(userId, projectId, documentId, versionId));
    }

    @PutMapping("/documents/{documentId}/versions/{versionId}/read")
    public ApiResponse<DocumentReadResponse> recordRead(
            @LoginUserId Long userId, @PathVariable Long projectId,
            @PathVariable Long documentId, @PathVariable Long versionId) {
        return ApiResponse.of(service.recordRead(userId, projectId, documentId, versionId));
    }

    @GetMapping("/tasks/{taskId}/documents/versions/{versionId}/draft")
    public ApiResponse<DraftResponse> getDraft(@LoginUserId Long userId, @PathVariable Long projectId,
                                               @PathVariable Long taskId, @PathVariable Long versionId) {
        return ApiResponse.of(service.getDraft(userId, projectId, taskId, versionId));
    }

    @PostMapping("/documents/{documentId}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DocumentVersionResponse> createRevisionDraft(
            @LoginUserId Long userId, @PathVariable Long projectId, @PathVariable Long documentId,
            @Valid @RequestBody CreateRevisionDraftRequest request) {
        return ApiResponse.of(service.createRevisionDraft(userId, projectId, documentId, request.baseVersionId()));
    }

    @PatchMapping("/documents/{documentId}/versions/{versionId}")
    public ApiResponse<DocumentVersionResponse> patchDraft(
            @LoginUserId Long userId, @PathVariable Long projectId, @PathVariable Long documentId,
            @PathVariable Long versionId, @Valid @RequestBody PatchDraftRequest request) {
        return ApiResponse.of(service.patchDraft(userId, projectId, documentId, versionId, request));
    }

    @PostMapping("/documents/{documentId}/versions/{versionId}/publication")
    public ApiResponse<PublicationResponse> publish(@LoginUserId Long userId, @PathVariable Long projectId,
                                                    @PathVariable Long documentId, @PathVariable Long versionId,
                                                    @Valid @RequestBody PublicationRequest request) {
        return ApiResponse.of(service.publish(userId, projectId, documentId, versionId, request.expectedVersion()));
    }
}
