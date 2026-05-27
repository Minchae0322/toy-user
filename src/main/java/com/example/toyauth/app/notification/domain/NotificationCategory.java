package com.example.toyauth.app.notification.domain;

/**
 * 알림 카테고리.
 *
 * <p>새 알림 유형을 추가할 때는 enum 값만 늘리면 된다 (스키마 변경 불필요).
 * chat-service 측 enum 과 문자열 값이 일치해야 동기화 메시지가 정상 처리됨.
 */
public enum NotificationCategory {
    /** 팔로우 발생 */
    FOLLOW,
    /** 댓글 작성 */
    COMMENT,
    /** 좋아요 */
    LIKE,
    /** 멘션 */
    MENTION,
    /** 채팅 메시지 수신 */
    CHAT,
    /** 배틀 관련 (아이템 추가/승인 요청/초대/결과/마감) */
    BATTLE,
    /** 마케팅/프로모션 (default OFF 정책 권장) */
    MARKETING
}