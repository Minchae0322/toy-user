package com.example.toyauth.app.external.controller.dto;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.UserNotificationSetting;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 외부(chat-service 등) 시스템이 사용자 알림 설정 카피본을 조회할 때의 응답.
 *
 * <p>주 사용처: chat-service 가 자기 측 카피본의 TTL 만료 / 미스 발생 시 폴백 조회.
 * 평소엔 Kafka 의 {@code user.notification-settings} (compacted) 컨슘으로 카피본을 유지하고,
 * 이 REST 는 부트스트랩/리커버리 용도로만 사용한다.
 *
 * <p>default ON 정책: row 가 없는 (category, channel) 조합은 응답에 포함되지 않는다.
 * 호출자는 <strong>"응답에 없는 조합 = ON"</strong> 으로 해석해야 한다 — 사용자/내부 API 측과
 * 동일한 정책. 회원가입 시 seed 가 없는 이유와 같음.
 */
@Schema(description = "사용자 알림 설정 (외부 조회용)")
public record NotificationSettingsExternalDto(

    @Schema(description = "사용자 아이디")
    Long userId,

    @Schema(description = "OFF 토글된 (category, channel) 조합 목록. 응답에 없는 조합은 ON")
    List<Item> settings
) {

    @Schema(description = "단건 알림 설정 항목")
    public record Item(

        @Schema(description = "알림 카테고리")
        NotificationCategory category,

        @Schema(description = "알림 채널")
        NotificationChannel channel,

        @Schema(description = "활성 여부")
        boolean enabled
    ) {
        public static Item from(UserNotificationSetting entity) {
            return new Item(entity.getCategory(), entity.getChannel(), entity.isEnabled());
        }
    }

    public static NotificationSettingsExternalDto of(
        Long userId,
        List<UserNotificationSetting> entities
    ) {
        return new NotificationSettingsExternalDto(
            userId,
            entities.stream().map(Item::from).toList()
        );
    }
}
