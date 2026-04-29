package com.example.toyauth.app.notification.kafka.dto;

/**
 * 알림 이벤트의 대상 객체.
 *
 * <p>예: 댓글 알림이라면 댓글이 달린 게시글이 target (POST), 팔로우 알림이라면 팔로우 받은 사용자가 target (USER).
 *
 * @param type USER / POST / COMMENT / CHAT_ROOM 등
 * @param id   대상 객체 식별자
 */
public record NotificationTarget(
    String type,
    Long id
) {
}
