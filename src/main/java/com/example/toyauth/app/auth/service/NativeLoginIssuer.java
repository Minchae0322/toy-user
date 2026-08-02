package com.example.toyauth.app.auth.service;

import static com.example.toyauth.app.common.util.JwtProvider.REFRESH_TOKEN_EXPIRATION;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.RefreshToken;
import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.dto.JwtDto;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.util.JwtProvider;
import com.example.toyauth.app.config.PrivacyPolicyProperties;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 네이티브 앱 로그인 공통 처리.
 *
 * 각 provider 별 native 서비스(AppleNativeAuthService, GoogleNativeAuthService, ...)는
 * 외부 토큰을 검증해 OAuth2UserProfile 까지 만들고, 이후의 사용자 매핑/JWT 발급/쿠키 설정은
 * 모두 이 클래스에 위임한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NativeLoginIssuer {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProvider jwtProvider;
    private final PrivacyPolicyProperties privacyPolicyProperties;

    @Transactional
    public LoginResponseDto issue(OAuth2UserProfile profile, HttpServletResponse response) {
        log.info("[auth-login] 네이티브 로그인 요청: provider={} providerId={} email={}",
            profile.getProvider(), profile.getId(), profile.getEmail());

        boolean[] isNew = { false };
        User user = userRepository.findByProviderIdAndProviderAndActivated(
                profile.getId(), Provider.ofProvider(profile.getProvider()), true)
            .orElseGet(() -> {
                isNew[0] = true;
                User saved = userRepository.save(profile.toEntity());
                log.info("[auth-login] 신규 사용자 생성: userId={} provider={} providerId={}",
                    saved.getId(), profile.getProvider(), profile.getId());
                return saved;
            });

        if (!isNew[0]) {
            log.info("[auth-login] 기존 사용자 로그인: userId={} provider={} providerId={}",
                user.getId(), profile.getProvider(), profile.getId());
        }

        Authentication auth = toAuthentication(user);
        JwtDto jwtDto = jwtProvider.generateAccessAndRefreshTokens(auth);

        saveOrRenewRefreshToken(user.getId(), jwtDto.getRefreshToken());
        addRefreshTokenCookie(response, jwtDto.getRefreshToken());

        log.info("[auth-login] 자체 JWT 발급 완료: userId={} provider={}", user.getId(), profile.getProvider());

        return LoginResponseDto.builder()
            .accessToken(jwtDto.getAccessToken())
            .consentRequired(user.isPrivacyPolicyConsentRequired(
                privacyPolicyProperties.getCurrentVersion()))
            .build();
    }

    private Authentication toAuthentication(User user) {
        MyUserDetails userDetails = MyUserDetails.fromUser(user);
        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }

    private void saveOrRenewRefreshToken(Long userId, String refreshToken) {
        Instant expiry = Instant.now().plusMillis(REFRESH_TOKEN_EXPIRATION);
        refreshTokenRepository.findByUserId(userId).ifPresentOrElse(
            existing -> existing.renew(refreshToken, expiry),
            () -> refreshTokenRepository.save(RefreshToken.builder()
                .userId(userId)
                .token(refreshToken)
                .expiryDate(expiry)
                .build())
        );
    }

    private void addRefreshTokenCookie(HttpServletResponse response, String refreshToken) {
        ResponseCookie cookie = ResponseCookie.from("refreshToken", refreshToken)
            .httpOnly(true)
            .secure(true)
            .path("/")
            .maxAge(REFRESH_TOKEN_EXPIRATION / 1000)
            .sameSite("Strict")
            .build();
        response.addHeader("Set-Cookie", cookie.toString());
    }
}
