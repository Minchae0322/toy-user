package com.example.toyauth.app.notification.controller.dto;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 알림 설정 변경 요청 DTO 집합.
 */
public abstract class NotificationSettingRequest {

    @Schema(title = "알림 설정 단건 변경 요청")
    public record UpdateOne(
        @Schema(description = "알림 카테고리", example = "FOLLOW")
        @NotNull
        NotificationCategory category,

        @Schema(description = "알림 채널", example = "IN_APP")
        @NotNull
        NotificationChannel channel,

        @Schema(description = "수신 여부 (false 면 차단)")
        @NotNull
        Boolean enabled
    ) {
    }

    /**
     * 일괄 토글 — 설정 페이지에서 여러 카테고리를 한 번에 저장할 때 사용.
     */
    @Schema(title = "알림 설정 일괄 변경 요청")
    public record UpdateBulk(
        @Schema(description = "변경할 설정 항목 목록")
        @NotNull
        List<UpdateOne> settings
    ) {
    }
}
