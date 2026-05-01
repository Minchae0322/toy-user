package com.example.toyauth.app.config;

import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Kafka 토픽 declarative 선언.
 *
 * <p>{@code KafkaAdmin} 이 부팅 시 idempotent 하게 토픽을 ensure 한다 — 없으면 생성, 있으면 그대로.
 * user-region 이 알림 도메인의 source of truth 이므로 토픽 spec(partition / cleanup.policy /
 * retention) 도 여기서 관리한다. chat-service 는 spec 을 추측하지 말고 이 정의를 따른다.
 *
 * <p>주의: {@link NewTopic} 은 "없을 때만 생성"이라 이미 만들어진 토픽의 partition 수나
 * config 를 변경하지 못한다. 운영 환경에서 spec 을 바꾸려면 {@code kafka-topics.sh} 또는
 * IaC(Terraform) 로 직접 alter 해야 한다.
 */
@Configuration
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class KafkaTopicConfig {

    @Value("${app.kafka.notification.events-topic}")
    private String eventsTopic;

    @Value("${app.kafka.notification.settings-topic}")
    private String settingsTopic;

    @Value("${app.kafka.notification.fcm-tokens-topic}")
    private String fcmTokensTopic;

    /**
     * 환경별 replica 수. 로컬/개발은 단일 브로커라 1, 운영은 3 권장.
     */
    @Value("${app.kafka.replication-factor:1}")
    private short replicationFactor;

    /**
     * 알림 이벤트 토픽 (일반 토픽).
     *
     * <p>key={@code recipientUserId} 로 같은 수신자 이벤트는 같은 파티션에 떨어져 사용자별
     * 순서가 보장된다. 7일 지난 이벤트는 더 이상 발송 의미가 없어 retention 으로 삭제한다.
     */
    @Bean
    public NewTopic notificationsTopic() {
        return TopicBuilder.name(eventsTopic)
            .partitions(3)
            .replicas(replicationFactor)
            .config(TopicConfig.RETENTION_MS_CONFIG,
                String.valueOf(Duration.ofDays(7).toMillis()))
            .build();
    }

    /**
     * 알림 설정 동기화 토픽 (compacted).
     *
     * <p>chat-service 신규 컨슈머가 붙어도 모든 사용자의 최신 설정을 replay 할 수 있도록
     * compact. {@code delete.retention.ms} 는 tombstone(설정 row 삭제 신호) 을 chat-service 가
     * 놓치지 않도록 7일로 둔다 — 디폴트 24시간은 컨슈머 다운 시간이 그 이상일 때 위험.
     */
    @Bean
    public NewTopic notificationSettingsTopic() {
        return TopicBuilder.name(settingsTopic)
            .partitions(3)
            .replicas(replicationFactor)
            .compact()
            .config(TopicConfig.DELETE_RETENTION_MS_CONFIG,
                String.valueOf(Duration.ofDays(7).toMillis()))
            .build();
    }

    /**
     * FCM 토큰 동기화 토픽 (compacted).
     *
     * <p>토큰 unregister / 소유권 이전 시 발행되는 {@code active=false} 메시지가 tombstone 처럼
     * 동작하므로 chat-service 가 다운된 동안에도 받을 수 있도록 보존 기간을 충분히 둔다.
     */
    @Bean
    public NewTopic fcmTokensTopic() {
        return TopicBuilder.name(fcmTokensTopic)
            .partitions(3)
            .replicas(replicationFactor)
            .compact()
            .config(TopicConfig.DELETE_RETENTION_MS_CONFIG,
                String.valueOf(Duration.ofDays(7).toMillis()))
            .build();
    }
}
