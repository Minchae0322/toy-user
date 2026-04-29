package com.example.toyauth.app.notification.kafka.dto;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 알림 이벤트 페이로드 — 토픽 {@code user.notifications} 로 발행되는 메시지 스키마.
 *
 * <p>chat-service 측 {@code com.example.toychat.app.userNotification.dto.KafkaNotificationDto}
 * 와 JSON 필드 구조가 호환되어야 한다 (USE_TYPE_INFO_HEADERS=false 이므로 클래스 풀패스는 무관).
 *
 * @param eventId       멱등키 (ULID). chat-service 가 중복 발송을 막기 위해 dedup key 로 사용.
 * @param occurredAt    이벤트 발생 시각
 * @param schemaVersion 페이로드 스키마 버전. 깨지는 변경 시 증가.
 * @param eventType     이벤트 타입 (FOLLOW_CREATED, COMMENT_CREATED, ...)
 * @param category      알림 카테고리 — chat-service 가 사용자 설정과 매칭하여 OFF 면 차단
 * @param channel       발송 채널 (PUSH/EMAIL/IN_APP)
 * @param recipientUserId 수신자 userId — Kafka 메시지 key 와 동일하게 들어감
 * @param actor         행위자 (시스템 알림 등은 null)
 * @param target        대상 객체 (없으면 null)
 * @param metadata      이벤트별 추가 정보 (commentId, previewText 등 자유 형식)
 */
public record KafkaNotificationDto(
    String eventId,
    LocalDateTime occurredAt,
    int schemaVersion,
    String eventType,
    NotificationCategory category,
    NotificationChannel channel,
    Long recipientUserId,
    NotificationActor actor,
    NotificationTarget target,
    Map<String, Object> metadata
) {
}
