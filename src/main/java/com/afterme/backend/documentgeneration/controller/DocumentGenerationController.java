package com.afterme.backend.documentgeneration.controller;

import org.springframework.http.HttpStatus;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationJob;
import com.afterme.backend.documentgeneration.dto.DocumentGenerationDtos.GenerationRequest;
import com.afterme.backend.documentgeneration.service.DocumentGenerationService;
import com.afterme.backend.global.response.ApiResponse;
import com.afterme.backend.global.security.LoginUserId;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/handovers/{projectId}")
public class DocumentGenerationController {

    private final DocumentGenerationService generations;

    @PostMapping("/tasks/{taskId}/document-generation-jobs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ResponseEntity<ApiResponse<GenerationJob>> request(@LoginUserId Long userId, @PathVariable Long projectId,
                                                              @PathVariable Long taskId,
                                                              @Valid @RequestBody GenerationRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.of(generations.request(userId, projectId, taskId, request)));
    }
}