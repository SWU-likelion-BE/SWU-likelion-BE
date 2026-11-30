package com.afterme.backend.user.service;

import com.afterme.backend.auth.repository.RefreshTokenRepository;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.organization.domain.OrganizationMemberStatus;
import com.afterme.backend.organization.repository.OrganizationMemberRepository;
import com.afterme.backend.user.domain.User;
import com.afterme.backend.user.dto.UpdateProfileRequest;
import com.afterme.backend.user.dto.UserOrganizationResponse;
import com.afterme.backend.user.dto.UserProfileResponse;
import com.afterme.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final Clock clock;
    private final RefreshTokenRepository refreshTokenRepository;
    private final OrganizationMemberRepository organizationMembers;

    @Transactional(readOnly = true)
    public List<UserOrganizationResponse> listOrganizations(Long userId) {
        return organizationMembers.findAllByUser_IdAndStatusOrderByOrganization_IdAsc(userId, OrganizationMemberStatus.ACTIVE)
                .stream()
                .map(member -> new UserOrganizationResponse(member.getOrganization().getId().toString(),
                        member.getId().toString(), member.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(Long userId) {
        return UserProfileResponse.from(getUser(userId));
    }

    @Transactional
    public UserProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = getUser(userId);
        user.updateName(request.name().trim());
        return UserProfileResponse.from(user);
    }

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    @Transactional
    public void withdraw(Long userId){
        User user = getUser(userId);
        user.withdraw(clock.instant());
        refreshTokenRepository.deleteAllByUserId(userId);
    }
}
