package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.UserNotificationSetting;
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

    /**
     * 변경된 {@link UserNotificationSetting} entity 로부터 이벤트 생성.
     *
     * <p>엔터티 매핑 책임을 호출자(서비스 코드)에서 이벤트 자체로 옮긴다 — 엔터티 필드가
     * 추가/리네임 되어도 영향 범위가 이 record 안으로 갇힌다.
     *
     * <p>{@code updatedAt} 은 entity 의 값이 아닌 {@code LocalDateTime.now()} 를 쓰는데,
     * 신규 INSERT 케이스에서 JPA flush 가 commit 시점에 일어나기 때문에 publish 시점에는
     * {@code entity.getUpdatedAt()} 이 아직 채워지지 않았을 수 있어서다.
     */
    public static NotificationSettingChangedEvent from(UserNotificationSetting entity) {
        return new NotificationSettingChangedEvent(
            entity.getUserId(),
            entity.getCategory(),
            entity.getChannel(),
            entity.isEnabled(),
            LocalDateTime.now()
        );
    }
}
