package com.afterme.backend.user.controller;

import com.afterme.backend.global.response.ApiResponse;
import com.afterme.backend.global.security.LoginUserId;
import com.afterme.backend.user.dto.UpdateProfileRequest;
import com.afterme.backend.user.dto.UserOrganizationResponse;
import com.afterme.backend.user.dto.UserProfileResponse;
import com.afterme.backend.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/me/organizations")
    public ApiResponse<List<UserOrganizationResponse>> listMyOrganizations(@LoginUserId Long userId) {
        return ApiResponse.of(userService.listOrganizations(userId));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> getMyProfile(
            @LoginUserId Long userId
    ) {
        return ResponseEntity.ok(ApiResponse.of(userService.getProfile(userId)));
    }

    @PatchMapping("/me")
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateMyProfile(
            @LoginUserId Long userId,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.of(userService.updateProfile(userId, request)));
    }

    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public ResponseEntity<Void> withdrawAccount(
            @LoginUserId Long userId
    ){
        userService.withdraw(userId);
        return ResponseEntity.noContent().build();
    }
}
