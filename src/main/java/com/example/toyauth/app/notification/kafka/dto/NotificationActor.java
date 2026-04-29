package com.example.toyauth.app.notification.kafka.dto;

/**
 * 알림 이벤트 행위자(actor) — 시스템 알림 등은 null 가능.
 *
 * <p>chat-service 가 푸시 메시지 본문 구성 시 user-region 을 재조회하지 않도록
 * nickname/profileImageUrl 을 페이로드에 포함한다.
 */
public record NotificationActor(
    Long userId,
    String nickname,
    String profileImageUrl
) {
}
