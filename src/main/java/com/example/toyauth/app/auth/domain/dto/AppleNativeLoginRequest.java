package com.example.toyauth.app.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * iOS Capacitor 의 @capacitor-community/apple-sign-in 플러그인이 보내는 페이로드.
 *
 * 플러그인이 native ASAuthorizationAppleIDProvider 를 호출해서 받은 결과를 그대로 백엔드에 전달.
 */
public record AppleNativeLoginRequest(
    @NotBlank(message = "identityToken 은 필수입니다.")
    String identityToken
) {}
