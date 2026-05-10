package com.example.toyauth.app.auth.domain.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Naver 네이티브 SDK 가 받은 access_token 을 그대로 백엔드에 전달.
 *
 * 백엔드는 이 토큰으로 https://openapi.naver.com/v1/nid/me 를 호출해 사용자 정보를 받는다.
 */
public record NaverNativeLoginRequest(
    @NotBlank(message = "accessToken 은 필수입니다.")
    String accessToken
) {}
