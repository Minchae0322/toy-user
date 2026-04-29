package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.kafka.dto.NotificationActor;
import com.example.toyauth.app.notification.kafka.dto.NotificationTarget;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 사용자 알림 발생 이벤트 추상 타입.
 *
 * <p>각 도메인(follow/comment/like 등)에서 자기 발생 시점에 구현체를 만들어 발행한다.
 * 발행은 Spring {@link org.springframework.context.ApplicationEventPublisher} 로 하고,
 * AFTER_COMMIT 단계에서 {@code UserNotificationKafkaPublisher} 가 받아 Kafka 로 송출한다.
 *
 * <p>각 구현체는 {@link #toEventType()} 만 정의하면 되고,
 * 나머지 카테고리/채널/페이로드 필드는 본 추상 클래스의 default 가 사용된다.
 */
public abstract class UserNotificationEvent {

    /** ULID-like 멱등키. UUID 로 간소화. */
    public final String eventId = UUID.randomUUID().toString();
    public final LocalDateTime occurredAt = LocalDateTime.now();
    public final int schemaVersion = 1;

    /** 알림 수신자 userId. */
    public abstract Long recipientUserId();

    /** 이벤트 타입 코드 (예: FOLLOW_CREATED). chat-service 의 라우팅 키. */
    public abstract String toEventType();

    /** 카테고리 — 사용자 알림 설정 매칭에 사용. */
    public abstract NotificationCategory category();

    /** 발송 채널 — 현재는 PUSH 가 기본. 멀티 채널 지원 시 채널별 이벤트로 분기 가능. */
    public NotificationChannel channel() {
        return NotificationChannel.PUSH;
    }

    /** 행위자. 시스템 알림 등은 null. */
    public NotificationActor actor() {
        return null;
    }

    /** 대상 객체. 없으면 null. */
    public NotificationTarget target() {
        return null;
    }

    /** 이벤트별 추가 정보 (commentId, previewText 등). 비어있으면 빈 맵. */
    public Map<String, Object> metadata() {
        return Map.of();
    }
}
