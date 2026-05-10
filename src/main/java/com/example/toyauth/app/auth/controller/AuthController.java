package com.example.toyauth.app.auth.controller;

import com.example.toyauth.app.auth.domain.dto.AppleNativeLoginRequest;
import com.example.toyauth.app.auth.domain.dto.GoogleNativeLoginRequest;
import com.example.toyauth.app.auth.domain.dto.LoginRequestDto;
import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.domain.dto.NaverNativeLoginRequest;
import com.example.toyauth.app.auth.domain.dto.TokenReissueResponseDto;
import com.example.toyauth.app.auth.service.AppleNativeAuthService;
import com.example.toyauth.app.auth.service.AuthService;
import com.example.toyauth.app.auth.service.GoogleNativeAuthService;
import com.example.toyauth.app.auth.service.NaverNativeAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "AuthController", description = "사용자 로그인")
@RestController
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
@RequestMapping
public class AuthController {

    private final AuthService authService;
    private final AppleNativeAuthService appleNativeAuthService;
    private final GoogleNativeAuthService googleNativeAuthService;
    private final NaverNativeAuthService naverNativeAuthService;

    @PostMapping("/login")
    @Operation(summary = "사용자 로그인", tags = "AuthController")
    public ResponseEntity<LoginResponseDto> login(
        @RequestBody @Valid LoginRequestDto loginRequestDto,
        HttpServletResponse response) {

        LoginResponseDto loginResponse = authService.login(loginRequestDto, response);

        return ResponseEntity.ok(loginResponse);
    }

    @PostMapping("/reissue")
    @Operation(summary = "Access Token 재발급 (HttpOnly Cookie)", tags = "AuthController")
    public ResponseEntity<TokenReissueResponseDto> reissue(
        @CookieValue(name = "refreshToken", required = false) String refreshToken,
        HttpServletResponse response) {
        TokenReissueResponseDto tokenResponse = authService.reissue(refreshToken, response);

        return ResponseEntity.ok(tokenResponse);
    }

    @GetMapping("/oauth2/authorization/github")
    @Operation(summary = "깃헙 oauth2 로그인",
            tags = "AuthController")
    public void githubLogin() {}

    @PostMapping("/login/apple/native")
    @Operation(summary = "애플 네이티브 로그인 (iOS Capacitor)",
            description = "Capacitor 플러그인이 받은 identityToken 으로 로그인 처리. 자체 access token 반환 + refreshToken 쿠키.",
            tags = "AuthController")
    public ResponseEntity<LoginResponseDto> appleNativeLogin(
        @RequestBody @Valid AppleNativeLoginRequest request,
        HttpServletResponse response) {
        return ResponseEntity.ok(
            appleNativeAuthService.loginWithIdentityToken(request.identityToken(), response));
    }

    @PostMapping("/login/google/native")
    @Operation(summary = "구글 네이티브 로그인 (Capacitor)",
            description = "Capacitor 플러그인이 받은 idToken 으로 로그인 처리.",
            tags = "AuthController")
    public ResponseEntity<LoginResponseDto> googleNativeLogin(
        @RequestBody @Valid GoogleNativeLoginRequest request,
        HttpServletResponse response) {
        return ResponseEntity.ok(
            googleNativeAuthService.loginWithIdToken(request.idToken(), response));
    }

    @PostMapping("/login/naver/native")
    @Operation(summary = "네이버 네이티브 로그인 (Capacitor)",
            description = "Naver SDK 가 받은 accessToken 으로 로그인 처리.",
            tags = "AuthController")
    public ResponseEntity<LoginResponseDto> naverNativeLogin(
        @RequestBody @Valid NaverNativeLoginRequest request,
        HttpServletResponse response) {
        return ResponseEntity.ok(
            naverNativeAuthService.loginWithAccessToken(request.accessToken(), response));
    }


}
