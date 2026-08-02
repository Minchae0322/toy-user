package com.example.toyauth.app.notification.controller;

import com.example.toyauth.app.common.annotation.CheckUserOwn;
import com.example.toyauth.app.notification.controller.dto.NotificationSettingRequest;
import com.example.toyauth.app.notification.controller.dto.NotificationSettingResponse;
import com.example.toyauth.app.notification.service.UserNotificationSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "UserNotificationSettingController", description = "사용자 알림 설정")
@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping("/user/{userId}/notification-settings")
public class UserNotificationSettingController {

    private final UserNotificationSettingService settingService;

    /**
     * 사용자 알림 설정 전체 조회.
     *
     * <p>응답에 포함되지 않은 (카테고리, 채널) 조합은 클라이언트가 default ON 으로 표시.
     */
    @GetMapping
    @Operation(summary = "알림 설정 조회")
    @CheckUserOwn
    public ResponseEntity<NotificationSettingResponse.ListResponse> getSettings(
        @PathVariable Long userId
    ) {
        return ResponseEntity.ok(settingService.getSettings(userId));
    }

    /**
     * 알림 설정 단건 변경 (upsert).
     */
    @PutMapping
    @Operation(summary = "알림 설정 단건 변경")
    @CheckUserOwn
    public ResponseEntity<NotificationSettingResponse.Item> updateOne(
        @PathVariable Long userId,
        @Valid @RequestBody NotificationSettingRequest.UpdateOne request
    ) {
        log.info("[notify] 알림 설정 변경 - userId: {}, category: {}, channel: {}, enabled: {}",
            userId, request.category(), request.channel(), request.enabled());
        return ResponseEntity.ok(settingService.updateOne(userId, request));
    }

    /**
     * 알림 설정 일괄 변경 — 설정 페이지에서 다수 항목 한 번에 저장.
     */
    @PutMapping("/bulk")
    @Operation(summary = "알림 설정 일괄 변경")
    @CheckUserOwn
    public ResponseEntity<NotificationSettingResponse.ListResponse> updateBulk(
        @PathVariable Long userId,
        @Valid @RequestBody NotificationSettingRequest.UpdateBulk request
    ) {
        log.info("[notify] 알림 설정 일괄 변경 - userId: {}, count: {}", userId, request.settings().size());
        return ResponseEntity.ok(settingService.updateBulk(userId, request));
    }
}
