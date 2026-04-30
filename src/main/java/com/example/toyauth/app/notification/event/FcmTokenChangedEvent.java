package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.user.fcm.domain.FcmTokenPlatform;
import java.time.LocalDateTime;

/**
 * FCM 토큰 변경 도메인 이벤트.
 *
 * <p>FCM 토큰이 등록/갱신/삭제되거나 디바이스 소유권이 다른 사용자로 이전될 때 발행된다.
 * 서비스 트랜잭션 내부에서 {@link org.springframework.context.ApplicationEventPublisher}
 * 로 발행되며, AFTER_COMMIT 단계에서 {@code FcmTokenKafkaPublisher} 가 받아
 * compacted topic({@code user.fcm-tokens}) 으로 동기화 메시지를 발행한다.
 *
 * <p>활성/비활성 표현:
 * <ul>
 *   <li>{@code active=true} : (userId, deviceId) 조합이 살아있고 {@code token} 으로 발송 가능</li>
 *   <li>{@code active=false}: 해당 (userId, deviceId) 조합이 더 이상 발송 대상이 아님 (삭제/소유권 이전 등).
 *       chat-service 는 자기 카피본에서 해당 키를 제거하거나 비활성 처리한다.
 *       이때 {@code token} 은 마지막 알려진 값이거나 null 일 수 있다.</li>
 * </ul>
 */
public record FcmTokenChangedEvent(
    Long userId,
    String deviceId,
    String token,
    FcmTokenPlatform platform,
    boolean active,
    LocalDateTime updatedAt
) {

    public static FcmTokenChangedEvent activated(Long userId, String deviceId, String token,
        FcmTokenPlatform platform, LocalDateTime updatedAt) {
        return new FcmTokenChangedEvent(userId, deviceId, token, platform, true, updatedAt);
    }

    public static FcmTokenChangedEvent deactivated(Long userId, String deviceId, String token,
        FcmTokenPlatform platform, LocalDateTime updatedAt) {
        return new FcmTokenChangedEvent(userId, deviceId, token, platform, false, updatedAt);
    }
}
