package com.example.toyauth.app.notification.domain;

/**
 * 알림이 가리키는 대상 객체 타입 — chat-service 가 actionUrl 라우팅/딥링크 검증에 사용.
 *
 * <p>chat-service 의 동명 enum 과 값 이름이 일치해야 한다.
 */
public enum NotificationReferenceType {
    FEED,
    BATTLE,
    BATTLE_ITEM,
    CHAT_ROOM,
    USER,
    SYSTEM
}
