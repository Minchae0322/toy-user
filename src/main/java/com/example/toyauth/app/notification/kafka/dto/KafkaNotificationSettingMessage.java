package com.example.toyauth.app.notification.kafka.dto;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import java.time.LocalDateTime;

/**
 * 알림 설정 동기화 메시지 (compacted topic 페이로드).
 *
 * <p>토픽: {@code user.notification-settings} (log compaction 적용)
 * <br>key  : {@code "{userId}:{category}:{channel}"}
 *
 * <p>chat-service 는 이 메시지를 컨슘하여 자기 측 로컬 캐시/DB 를 upsert 한다.
 * 발송 시점에는 chat-service 가 이 카피본만 보고 OFF 인지 판단.
 */
public record KafkaNotificationSettingMessage(
    Long userId,
    NotificationCategory category,
    NotificationChannel channel,
    boolean enabled,
    LocalDateTime updatedAt
) {
}
