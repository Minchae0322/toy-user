package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.notification.kafka.dto.KafkaNotificationDto;

/**
 * 사용자 알림 발생 이벤트 추상 타입.
 *
 * <p>각 도메인(follow / 향후 추가될 도메인)에서 발생 시점에 구현체를 만들어 발행한다.
 * 발행은 Spring {@link org.springframework.context.ApplicationEventPublisher} 로 하고,
 * AFTER_COMMIT 단계에서 {@code UserNotificationKafkaPublisher} 가 받아 Kafka 로 송출한다.
 *
 * <p>구현체는 {@link #toKafkaDto()} 하나만 정의한다 —
 * chat-service / content-service 와 호환되는 페이로드 스키마(필드 11개) 를 한 번에 빌드해서 반환.
 */
public abstract class UserNotificationEvent {

    /** Kafka 로 송출할 페이로드 — chat-service consumer 호환 형태. */
    public abstract KafkaNotificationDto toKafkaDto();
}
