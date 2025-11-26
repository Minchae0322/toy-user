package com.example.toyauth.app.auth.service;

import static com.example.toyauth.app.common.util.JwtProvider.REFRESH_TOKEN_EXPIRATION;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.RefreshToken;
import com.example.toyauth.app.auth.domain.dto.LoginRequestDto;
import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.dto.JwtDto;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;

import com.example.toyauth.app.common.util.JwtProvider;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor

public class AuthService  {

    private final AuthenticationManager authenticationManager;
    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;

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
            .build();
    }

    /**
     * 사용자 인증 처리
     */
    private Authentication authenticate(LoginRequestDto loginRequestDto) {
        UsernamePasswordAuthenticationToken authenticationToken =
            new UsernamePasswordAuthenticationToken(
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
