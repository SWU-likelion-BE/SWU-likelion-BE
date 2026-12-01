package com.afterme.backend.auth.service;

import com.afterme.backend.auth.domain.RefreshToken;
import com.afterme.backend.auth.dto.LoginRequest;
import com.afterme.backend.auth.dto.SignupRequest;
import com.afterme.backend.auth.dto.SignupResponse;
import com.afterme.backend.auth.dto.TokenResponse;
import com.afterme.backend.auth.repository.RefreshTokenRepository;
import com.afterme.backend.global.exception.BusinessException;
import com.afterme.backend.global.exception.ErrorCode;
import com.afterme.backend.global.security.TokenProvider;
import com.afterme.backend.organization.domain.Organization;
import com.afterme.backend.organization.domain.OrganizationMember;
import com.afterme.backend.organization.repository.OrganizationRepository;
import com.afterme.backend.organization.repository.OrganizationMemberRepository;
import com.afterme.backend.user.domain.User;
import com.afterme.backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.BatchUpdateException;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenProvider tokenProvider;
    private final LoginPolicyProperties loginPolicy;
    private final Clock clock;
    private final OrganizationRepository organizations;
    private final OrganizationMemberRepository organizationMembers;

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        User user = User.create(
                email,
                passwordEncoder.encode(request.password()),
                request.name().trim()
        );

        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            // 동시에 같은 이메일로 가입한 경우 unique 제약으로 막힌다.
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        Organization organization = organizations.save(Organization.ownedBy(savedUser));
        organizationMembers.save(OrganizationMember.activeMember(organization, savedUser));
        return SignupResponse.from(savedUser);
    }

    /**
     * 실패 횟수 기록은 예외를 던져도 커밋되어야 하므로 BusinessException에서는 롤백하지 않는다.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse login(LoginRequest request) {
        Instant now = clock.instant();
        User user = userRepository.findByEmail(normalizeEmail(request.email()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        if (user.isWithdrawn()){
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.isLocked(now)) {
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            boolean locked = user.recordLoginFailure(
                    loginPolicy.maxFailedAttempts(), loginPolicy.lockDuration(), now);
            throw new BusinessException(
                    locked ? ErrorCode.ACCOUNT_LOCKED : ErrorCode.INVALID_CREDENTIALS);
        }

        user.recordLoginSuccess();
        return issueTokens(user.getId(), now);
    }

    private TokenResponse issueTokens(Long userId, Instant now) {
        String accessToken = tokenProvider.createAccessToken(userId, now);
        String refreshToken = tokenProvider.createRefreshToken();

        refreshTokenRepository.save(RefreshToken.create(
                userId,
                tokenProvider.hashRefreshToken(refreshToken),
                tokenProvider.refreshTokenExpiresAt(now),
                now
        ));

        return TokenResponse.bearer(accessToken, refreshToken, tokenProvider.accessTokenTtlSeconds());
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public TokenResponse refresh(String rawRefreshToken){
        RefreshToken token = findRefreshTokenForUpdate(rawRefreshToken);
        Instant now = clock.instant();
        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

        if(token.isExpired(now)){
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        if(user.isWithdrawn()){
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        refreshTokenRepository.delete(token);
        return issueTokens(token.getUserId(), now);
    }

    @Transactional
    public void logout(Long userId, String rawRefreshToken) {
        RefreshToken token = findRefreshTokenForUpdate(rawRefreshToken);

        if (!userId.equals(token.getUserId())) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        refreshTokenRepository.delete(token);
    }

    private RefreshToken findRefreshTokenForUpdate(String rawRefreshToken){
        String tokenHash = tokenProvider.hashRefreshToken(rawRefreshToken);
        return refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));
    }
}
