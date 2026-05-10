package com.example.toyauth.app.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * @codetrix-studio/capacitor-google-auth 등 Capacitor 플러그인이 보내는 페이로드.
 */
public record GoogleNativeLoginRequest(
    @NotBlank(message = "idToken 은 필수입니다.")
    String idToken
) {}
