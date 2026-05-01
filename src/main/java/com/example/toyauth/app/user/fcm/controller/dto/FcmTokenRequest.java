package com.example.toyauth.app.user.fcm.controller.dto;

import com.example.toyauth.app.user.fcm.domain.FcmTokenPlatform;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * FCM 토큰 등록/삭제 요청 DTO.
 */
public abstract class FcmTokenRequest {

    /**
     * 토큰 등록/갱신 (UPSERT) 요청.
     *
     * <p>같은 (userId, deviceId) 조합이 이미 있으면 토큰 값과 lastUsedAt 만 갱신,
     * 없으면 새로 INSERT 한다.</p>
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(title = "FCM 토큰 등록/갱신 요청")
    public static class Register {

        @Schema(description = "FCM 토큰", example = "fGx9...")
        @NotBlank
        @Size(max = 512)
        private String token;

        @Schema(description = "디바이스 식별자 (클라이언트 첫 설치 시 발급한 UUID 등)", example = "8f3b1f2c-...-7a")
        @NotBlank
        @Size(max = 64)
        private String deviceId;

        @Schema(description = "플랫폼", example = "ANDROID")
        @NotNull
        private FcmTokenPlatform platform;
    }

    /**
     * 토큰 삭제 (로그아웃 등) 요청.
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(title = "FCM 토큰 삭제 요청")
    public static class Unregister {

        @Schema(description = "삭제할 FCM 토큰", example = "fGx9...")
        @NotBlank
        @Size(max = 512)
        private String token;
    }
}
