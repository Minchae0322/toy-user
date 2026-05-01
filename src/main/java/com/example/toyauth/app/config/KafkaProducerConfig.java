package com.example.toyauth.app.config;

import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;

/**
 * Kafka Producer 설정.
 *
 * <p>chat-service 의 컨슈머 측 설정과 호환되도록 다음 규약을 따른다.
 * <ul>
 *   <li>key   : String (수신자 userId 등 라우팅 키)</li>
 *   <li>value : JSON 직렬화. {@code ADD_TYPE_INFO_HEADERS=false} → 컨슈머는 풀패스 클래스명을 모름</li>
 *   <li>idempotence=true / acks=all → exactly-once 발행 보장</li>
 * </ul>
 */
@Configuration
@ConditionalOnProperty(prefix = "app.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
public class KafkaProducerConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    @Value("${spring.kafka.producer.acks:all}")
    private String acks;

    @Value("${spring.kafka.producer.retries:3}")
    private Integer retries;

    @Value("${spring.kafka.producer.properties.enable.idempotence:true}")
    private Boolean idempotence;

    /**
     * Producer 공통 속성.
     */
    private Map<String, Object> producerProps() {
        Map<String, Object> props = new HashMap<>();

        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        // 클래스 풀패스를 헤더에 박지 않음 → chat-service 가 자기 패키지의 DTO 로 역직렬화 가능
        props.put(JsonSerializer.ADD_TYPE_INFO_HEADERS, false);

        // 신뢰성 설정
        props.put(ProducerConfig.ACKS_CONFIG, acks);
        props.put(ProducerConfig.RETRIES_CONFIG, retries);
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, idempotence);
        props.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 120000);
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 30000);

        return props;
    }

    /**
     * 알림 이벤트/설정 동기화 양쪽에서 공용으로 사용하는 ProducerFactory.
     */
    @Bean
    public ProducerFactory<String, Object> notificationProducerFactory() {
        return new DefaultKafkaProducerFactory<>(producerProps());
    }

    /**
     * 알림 도메인용 KafkaTemplate. 도메인 패키지 publisher 가 주입받아 사용.
     */
    @Bean
    public KafkaTemplate<String, Object> notificationKafkaTemplate(
        ProducerFactory<String, Object> notificationProducerFactory) {
        return new KafkaTemplate<>(notificationProducerFactory);
    }
}
