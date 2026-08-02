package com.example.toyauth.app.notification.kafka;

import com.example.toyauth.app.notification.event.NotificationSettingChangedEvent;
import com.example.toyauth.app.notification.kafka.dto.KafkaNotificationSettingMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 알림 설정 변경을 chat-service 로 동기화하는 Kafka publisher.
 *
 * <p>발행 정책:
 * <ul>
 *   <li>{@link TransactionPhase#AFTER_COMMIT} — DB 트랜잭션이 커밋된 후에만 발행하여
 *       롤백된 변경이 외부로 새지 않도록 한다.</li>
 *   <li>compacted topic 이므로 동일 key 의 최신 메시지가 보존된다 → key 설계가 핵심.</li>
 *   <li>key 형식: {@code "{userId}:{category}:{channel}"} → 같은 (사용자, 카테고리, 채널)
 *       조합의 최신 enabled 값만 유지됨.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NotificationSettingKafkaPublisher {

    private final KafkaTemplate<String, Object> notificationKafkaTemplate;

    @Value("${app.kafka.notification.settings-topic}")
    private String settingsTopic;

    /**
     * 알림 설정 변경 이벤트를 받아 compacted topic 으로 발행한다.
     *
     * <p>{@code KafkaTemplate.send} 는 producer accumulator 에 enqueue 만 하고
     * 실제 네트워크 전송은 producer IO 스레드가 처리하므로 호출자에 미치는 지연은 무시할 수 있는 수준.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSettingChanged(NotificationSettingChangedEvent event) {
        String key = buildKey(event);
        KafkaNotificationSettingMessage payload = new KafkaNotificationSettingMessage(
            event.userId(),
            event.category(),
            event.channel(),
            event.enabled(),
            event.updatedAt()
        );

        notificationKafkaTemplate.send(settingsTopic, key, payload)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    // 실패 시에도 DB 는 이미 커밋된 상태 — chat-service 카피가 잠시 stale 할 수 있음.
                    // 운영 단계에선 outbox 패턴 도입 검토.
                    log.error("[kafka] 알림 설정 동기화 발행 실패 - key: {}, payload: {}", key, payload, ex);
                } else {
                    log.debug("[kafka] 알림 설정 동기화 발행 - key: {}, offset: {}", key,
                        result.getRecordMetadata().offset());
                }
            });
    }

    /**
     * compacted topic key 생성.
     *
     * <p>{@code "{userId}:{category}:{channel}"} 형식으로 동일 조합의 최신 메시지만
     * 보존되도록 한다.
     */
    private String buildKey(NotificationSettingChangedEvent event) {
        return event.userId() + ":" + event.category().name() + ":" + event.channel().name();
    }
}
