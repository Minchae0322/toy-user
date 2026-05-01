package com.example.toyauth.app.notification.kafka.dto;

import com.example.toyauth.app.user.fcm.domain.FcmTokenPlatform;
import java.time.LocalDateTime;

/**
 * FCM 토큰 동기화 메시지 (compacted topic 페이로드).
 *
 * <p>토픽: {@code user.fcm-tokens} (log compaction 적용)
 * <br>key  : {@code "{userId}:{deviceId}"}
 *
 * <p>chat-service 는 이 메시지를 컨슘하여 자기 측 토큰 카피본을 upsert/제거한다.
 * 발송 시점에는 chat-service 가 이 카피본만 보고 푸시 발송한다.
 *
 * <p>{@code active=false} 인 경우 chat-service 는 해당 (userId, deviceId) 항목을
 * 자기 카피본에서 제거(또는 비활성)해야 한다. {@code token} 필드는 마지막 알려진 값이거나
 * null 일 수 있으므로 발송 키로 사용하지 않는다.
 */
public record KafkaFcmTokenMessage(
    Long userId,
    String deviceId,
    String token,
    FcmTokenPlatform platform,
    boolean active,
    LocalDateTime updatedAt
) {
}
