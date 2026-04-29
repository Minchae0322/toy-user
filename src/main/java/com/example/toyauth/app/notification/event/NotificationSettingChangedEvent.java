package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import java.time.LocalDateTime;

/**
 * 알림 설정 변경 도메인 이벤트.
 *
 * <p>서비스 트랜잭션 내부에서 {@link org.springframework.context.ApplicationEventPublisher}
 * 로 발행되며, AFTER_COMMIT 단계에서 Kafka publisher 가 받아
 * compacted topic({@code user.notification-settings}) 으로 동기화 메시지를 발행한다.
 */
public record NotificationSettingChangedEvent(
    Long userId,
    NotificationCategory category,
    NotificationChannel channel,
    boolean enabled,
    LocalDateTime updatedAt
) {
}
