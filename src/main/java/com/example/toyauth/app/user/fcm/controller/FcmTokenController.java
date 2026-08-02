package com.example.toyauth.app.user.fcm.controller;

import com.example.toyauth.app.common.annotation.CurrentUserId;
import com.example.toyauth.app.user.fcm.controller.dto.FcmTokenRequest;
import com.example.toyauth.app.user.fcm.service.FcmTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사용자 본인의 FCM 토큰을 등록/삭제하는 엔드포인트.
 *
 * <p>경로는 {@code /user/me/fcm-tokens} 로 통일 — 본인 외 토큰을 다루지 않는다.</p>
 */
@Tag(name = "FcmTokenController", description = "FCM 토큰 등록/삭제")
@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping("/user/me/fcm-tokens")
public class FcmTokenController {

    private final FcmTokenService fcmTokenService;

    @PostMapping
    @Operation(summary = "FCM 토큰 등록/갱신", description = "(user, deviceId) 단위 UPSERT")
    public ResponseEntity<Void> register(
        @CurrentUserId Long currentUserId,
        @Valid @RequestBody FcmTokenRequest.Register request
    ) {
        log.info("[fcm] 토큰 등록 요청 - userId={}, deviceId={}, platform={}",
            currentUserId, request.getDeviceId(), request.getPlatform());
        fcmTokenService.register(currentUserId, request);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping
    @Operation(summary = "FCM 토큰 삭제", description = "로그아웃/알림 거부 시 호출")
    public ResponseEntity<Void> unregister(
        @CurrentUserId Long currentUserId,
        @Valid @RequestBody FcmTokenRequest.Unregister request
    ) {
        log.info("[fcm] 토큰 삭제 요청 - userId={}", currentUserId);
        fcmTokenService.unregister(currentUserId, request);
        return ResponseEntity.ok().build();
    }
}
