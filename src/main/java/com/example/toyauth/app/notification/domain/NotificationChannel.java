package com.example.toyauth.app.notification.domain;

/**
 * 알림 발송 채널.
 *
 * <p>현재 활성 채널은 PUSH 1개. EMAIL/IN_APP 은 사전 정의해두고 추후 활성화.
 */
public enum NotificationChannel {
    PUSH,
    EMAIL,
    IN_APP
}
