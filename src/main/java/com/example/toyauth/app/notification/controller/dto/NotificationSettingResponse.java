package com.example.toyauth.app.notification.controller.dto;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.UserNotificationSetting;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 알림 설정 응답 DTO 집합.
 */
public abstract class NotificationSettingResponse {

    @Schema(title = "알림 설정 단건 응답")
    public record Item(
        NotificationCategory category,
        NotificationChannel channel,
        boolean enabled
    ) {
        public static Item of(UserNotificationSetting entity) {
            return new Item(entity.getCategory(), entity.getChannel(), entity.isEnabled());
        }
    }

    /**
     * 사용자 전체 설정 조회 응답.
     *
     * <p>row 가 없는 (category, channel) 조합은 default ON 정책에 따라 응답에서 생략.
     * 클라이언트는 "응답에 없는 = ON" 으로 해석.
     */
    @Schema(title = "알림 설정 전체 조회 응답")
    public record ListResponse(
        Long userId,
        List<Item> settings
    ) {
        public static ListResponse of(Long userId, List<UserNotificationSetting> entities) {
            List<Item> items = entities.stream().map(Item::of).toList();
            return new ListResponse(userId, items);
        }
    }
}
