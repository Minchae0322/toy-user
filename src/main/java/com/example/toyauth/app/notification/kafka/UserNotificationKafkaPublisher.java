package com.example.toyauth.app.notification.kafka;

import com.example.toyauth.app.notification.event.UserNotificationEvent;
import com.example.toyauth.app.notification.kafka.dto.KafkaNotificationDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 알림 이벤트 Kafka publisher — 토픽 {@code user.notifications}.
 *
 * <p>각 도메인 서비스는 {@link UserNotificationEvent} 구현체를 Spring
 * {@link org.springframework.context.ApplicationEventPublisher} 로 발행하면 되고,
 * 본 publisher 가 AFTER_COMMIT 단계에서 받아 Kafka 로 송출한다.
 *
 * <p><b>필터링 정책:</b> user-region 은 발행 시 사용자 알림 설정을 보지 않는다.
 * chat-service 가 자기 카피본(설정 동기화 토픽으로 받은) 으로 OFF 여부를 판단하여 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserNotificationKafkaPublisher {

    private final KafkaTemplate<String, Object> notificationKafkaTemplate;

    @Value("${app.kafka.notification.events-topic}")
    private String eventsTopic;

    /**
     * 도메인 알림 이벤트를 Kafka 페이로드로 변환하여 발행.
     *
     * <p>key = recipientUserId — 같은 수신자의 이벤트는 같은 파티션으로 가서 순서 보장 (예: 팔로우 → 빠른 언팔).
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotification(UserNotificationEvent event) {
        KafkaNotificationDto payload = toPayload(event);
        String key = String.valueOf(event.recipientUserId());

        notificationKafkaTemplate.send(eventsTopic, key, payload)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("알림 이벤트 발행 실패 - eventType: {}, recipient: {}, eventId: {}",
                        event.toEventType(), event.recipientUserId(), event.eventId, ex);
                } else {
                    log.debug("알림 이벤트 발행 - eventType: {}, recipient: {}, offset: {}",
                        event.toEventType(), event.recipientUserId(),
                        result.getRecordMetadata().offset());
                }
            });
    }

    /**
     * 도메인 이벤트 → Kafka 페이로드 매핑.
     */
    private KafkaNotificationDto toPayload(UserNotificationEvent event) {
        return new KafkaNotificationDto(
            event.eventId,
            event.occurredAt,
            event.schemaVersion,
            event.toEventType(),
            event.category(),
            event.channel(),
            event.recipientUserId(),
            event.actor(),
            event.target(),
            event.metadata()
        );
    }
}
