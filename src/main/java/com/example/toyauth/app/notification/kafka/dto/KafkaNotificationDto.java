package com.example.toyauth.app.notification.kafka.dto;

import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.NotificationReferenceType;
import com.example.toyauth.app.notification.domain.NotificationType;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 알림 이벤트 페이로드 — 토픽 {@code user.notifications} 로 발행되는 메시지 스키마.
 *
 * <p>chat-service 의 {@code com.example.toychat.app.userNotification.dto.KafkaNotificationDto},
 * content-service 의 {@code com.example.toycontent.app.kafka.dto.KafkaNotificationDto} 와
 * 필드명/타입이 호환되어야 한다. {@code ADD_TYPE_INFO_HEADERS=false} 라 클래스 풀패스는 무관.
 *
 * <p>본문 합성(title/content/actionUrl)을 producer 에서 한다 — 새 알림 타입 추가 시
 * {@link NotificationType} 한 곳만 늘리면 chat-service 코드 수정 없이도 텍스트가 함께 흘러간다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KafkaNotificationDto {

    private Long userId;
    private NotificationType type;
    private String title;
    private String content;

    private String referenceId;
    private NotificationReferenceType referenceType;

    /** 클릭 시 이동 경로 (예: /profile/123, /feed/456) */
    private String actionUrl;

    private List<NotificationChannel> channels;

    private Long actorId;
    private String actorNickname;
    private String actorProfileImageUrl;
}
