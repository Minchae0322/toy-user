package com.example.toyauth.app.notification.kafka;

import com.example.toyauth.app.notification.event.FcmTokenChangedEvent;
import com.example.toyauth.app.notification.kafka.dto.KafkaFcmTokenMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * FCM 토큰 변경을 chat-service 로 동기화하는 Kafka publisher.
 *
 * <p>발행 정책:
 * <ul>
 *   <li>{@link TransactionPhase#AFTER_COMMIT} — DB 트랜잭션이 커밋된 후에만 발행하여
 *       롤백된 변경이 외부로 새지 않도록 한다.</li>
 *   <li>compacted topic 이므로 동일 key 의 최신 메시지만 보존된다 → key 설계가 핵심.</li>
 *   <li>key 형식: {@code "{userId}:{deviceId}"} → 같은 (사용자, 디바이스) 조합의 최신 토큰/활성 상태만 유지.</li>
 * </ul>
 *
 * <p>동일 종류의 알림 도메인 동기화이므로 {@code NotificationSettingKafkaPublisher} 와
 * 같은 패턴(공용 {@code notificationKafkaTemplate}, AFTER_COMMIT, compacted)을 따른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class FcmTokenKafkaPublisher {

    private final KafkaTemplate<String, Object> notificationKafkaTemplate;

    @Value("${app.kafka.notification.fcm-tokens-topic}")
    private String fcmTokensTopic;

    /**
     * FCM 토큰 변경 이벤트를 받아 compacted topic 으로 발행한다.
     *
     * <p>{@code KafkaTemplate.send} 는 producer accumulator 에 enqueue 만 하고
     * 실제 네트워크 전송은 producer IO 스레드가 처리하므로 호출자에 미치는 지연은 무시할 수 있는 수준.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFcmTokenChanged(FcmTokenChangedEvent event) {
        String key = buildKey(event);
        KafkaFcmTokenMessage payload = new KafkaFcmTokenMessage(
            event.userId(),
            event.deviceId(),
            event.token(),
            event.platform(),
            event.active(),
            event.updatedAt()
        );

        notificationKafkaTemplate.send(fcmTokensTopic, key, payload)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    // 실패 시에도 DB 는 이미 커밋된 상태 — chat-service 카피가 잠시 stale 할 수 있음.
                    // 운영 단계에선 outbox 패턴 도입 검토.
                    log.error("[kafka] FCM 토큰 동기화 발행 실패 - key: {}, payload: {}", key, payload, ex);
                } else {
                    log.debug("[kafka] FCM 토큰 동기화 발행 - key: {}, active: {}, offset: {}",
                        key, event.active(), result.getRecordMetadata().offset());
                }
            });
    }

    /**
     * compacted topic key 생성.
     *
     * <p>{@code "{userId}:{deviceId}"} 형식으로 동일 디바이스의 최신 메시지만 보존되도록 한다.
     */
    private String buildKey(FcmTokenChangedEvent event) {
        return event.userId() + ":" + event.deviceId();
    }
}
