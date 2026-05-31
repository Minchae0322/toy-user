package com.example.toyauth.app.auth.service;

import static com.example.toyauth.app.common.util.JwtProvider.ACCESS_TOKEN_EXPIRATION;
import static com.example.toyauth.app.common.util.JwtProvider.REFRESH_TOKEN_EXPIRATION;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.RefreshToken;
import com.example.toyauth.app.auth.domain.dto.LoginRequestDto;
import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.domain.dto.TokenReissueResponseDto;
import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.dto.JwtDto;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.AuthErrorCode;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.common.util.JwtProvider;
import com.example.toyauth.app.config.PrivacyPolicyProperties;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.antlr.v4.runtime.Token;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor

public class AuthService  {

    private final AuthenticationManager authenticationManager;
    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final PrivacyPolicyProperties privacyPolicyProperties;

    /**
     * 로그인 처리 및 JWT 발급
     * @param loginRequestDto 로그인 요청 정보
     * @param response HttpServletResponse (Refresh Token 쿠키 설정용)
     * @return LoginResponseDto (Access Token + 사용자 정보)
     */
    @Transactional
    public LoginResponseDto login(LoginRequestDto loginRequestDto, HttpServletResponse response) {
        //사용자 인증
        Authentication authentication = authenticate(loginRequestDto);
        MyUserDetails userDetails = (MyUserDetails) authentication.getPrincipal();

        //JWT 토큰 생성
        JwtDto jwtDto = jwtProvider.generateAccessAndRefreshTokens(authentication);

        //Refresh Token DB 저장
        saveOrUpdateRefreshToken(userDetails.getUser().getId(), jwtDto.getRefreshToken());

        //Refresh Token HttpOnly 쿠키 설정
        setRefreshTokenCookie(response, jwtDto.getRefreshToken());

        //Access Token과 사용자 정보 반환
        return LoginResponseDto.builder()
            .accessToken(jwtDto.getAccessToken())
            .consentRequired(userDetails.getUser()
                .isPrivacyPolicyConsentRequired(privacyPolicyProperties.getCurrentVersion()))
            .build();
    }

    @Transactional
    public TokenReissueResponseDto reissue(String refreshToken, HttpServletResponse response) {
        //  Refresh Token 존재 여부 검증
        if (!StringUtils.hasText(refreshToken)) {
            throw new RestApiException(AuthErrorCode.REFRESH_TOKEN_NOT_FOUND);
        }

        // Refresh Token 유효성 검증
        if (!jwtProvider.validateToken(refreshToken)) {
            throw new RestApiException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        // DB에서 저장된 토큰 조회
        Long userId = jwtProvider.getUserId(refreshToken);
        RefreshToken savedToken = refreshTokenRepository.findById(userId)
            .orElseThrow(() -> new RestApiException(AuthErrorCode.REFRESH_TOKEN_NOT_MATCHED));

        // 토큰 일치 여부 확인
        if (!savedToken.getToken().equals(refreshToken)) {
            // 토큰 불일치 → 탈취 가능성 → 해당 사용자 토큰 삭제
            refreshTokenRepository.deleteById(userId);
            throw new RestApiException(AuthErrorCode.REFRESH_TOKEN_NOT_MATCHED);
        }

        User user = Objects.requireNonNull(userRepository.findById(userId).orElse(null));
        MyUserDetails userDetails = MyUserDetails.fromUser(user);

        //새 토큰 발급
        String newAccessToken = jwtProvider.generateToken(userDetails, ACCESS_TOKEN_EXPIRATION);
        String newRefreshToken = jwtProvider.generateToken(userDetails, REFRESH_TOKEN_EXPIRATION);

        Instant newExpiryDate = Instant.now().plusMillis(REFRESH_TOKEN_EXPIRATION);
        savedToken.renew(newRefreshToken, newExpiryDate);

        // 새 Refresh Token을 쿠키에 설정
        addRefreshTokenCookie(response, newRefreshToken);

        boolean consentRequired = user.isPrivacyPolicyConsentRequired(
            privacyPolicyProperties.getCurrentVersion());
        return TokenReissueResponseDto.of(newAccessToken, consentRequired);
    }

    private void addRefreshTokenCookie(HttpServletResponse response, String refreshToken) {
        ResponseCookie cookie = ResponseCookie.from("refreshToken", refreshToken)
            .httpOnly(true)
            .secure(true)   // 로컬 개발 시 false
            .path("/")
            .maxAge(Duration.ofMillis(REFRESH_TOKEN_EXPIRATION))
            .sameSite("Lax")
            .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /**
     * 사용자 인증 처리
     */
    private Authentication authenticate(LoginRequestDto loginRequestDto) {
        UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
            loginRequestDto.email(),
            loginRequestDto.password()
        );

        try {
            return authenticationManager.authenticate(authenticationToken);
        } catch (AuthenticationException e) {
            throw new RestApiException(UserErrorCode.LOGIN_FAILED);
        }
    }

    /**
     * Refresh Token DB 저장 또는 갱신
     */
    private void saveOrUpdateRefreshToken(Long userId, String refreshToken) {
        refreshTokenRepository.findByUserId(userId)
            .ifPresentOrElse(
                existingToken -> existingToken.renew(
                    refreshToken,
                    getTokenExpiresInAsInstant(REFRESH_TOKEN_EXPIRATION)
                ),
                () -> {
                    RefreshToken newRefreshToken = RefreshToken.builder()
                        .userId(userId)
                        .token(refreshToken)
                        .expiryDate(getTokenExpiresInAsInstant(REFRESH_TOKEN_EXPIRATION))
                        .build();
                    refreshTokenRepository.save(newRefreshToken);
                }
            );
    }

    /**
     * Refresh Token HttpOnly 쿠키 설정
     */
    private void setRefreshTokenCookie(HttpServletResponse response, String refreshToken) {
        ResponseCookie refreshTokenCookie = ResponseCookie
            .from("refreshToken", refreshToken)
            .httpOnly(true)        // JavaScript 접근 차단 (XSS 방어)
            .secure(true)          // HTTPS only
            .path("/")
            .maxAge(REFRESH_TOKEN_EXPIRATION / 1000) // 초 단위
            .sameSite("Strict")    // CSRF 방어
            .build();

        response.addHeader("Set-Cookie", refreshTokenCookie.toString());
    }

    /**
     * 토큰 만료 시간 계산
     */
    private Instant getTokenExpiresInAsInstant(long millis) {
        return Instant.now().plusMillis(millis);
    }



}
