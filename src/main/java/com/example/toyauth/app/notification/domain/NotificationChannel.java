package com.example.toyauth.app.notification.domain;

/**
 * 알림 발송 채널 — chat-service 의 동명 enum 과 값 이름이 일치해야 한다.
 */
public enum NotificationChannel {
    IN_APP,
    WEBSOCKET,
    PUSH
}
