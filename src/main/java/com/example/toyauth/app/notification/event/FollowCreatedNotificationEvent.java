package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.kafka.dto.NotificationActor;
import com.example.toyauth.app.notification.kafka.dto.NotificationTarget;

/**
 * 팔로우 발생 알림 이벤트.
 *
 * <p>recipient = 팔로우 받은 사람, actor = 팔로우 한 사람.
 * target 은 recipient 자기 자신(USER) 으로 둔다 — chat-service 에서 "내 프로필" 로 딥링크 가능.
 */
public class FollowCreatedNotificationEvent extends UserNotificationEvent {

    private final Long followerUserId;
    private final String followerNickname;
    private final String followerProfileImageUrl;
    private final Long followingUserId;

    public FollowCreatedNotificationEvent(
        Long followerUserId,
        String followerNickname,
        String followerProfileImageUrl,
        Long followingUserId
    ) {
        this.followerUserId = followerUserId;
        this.followerNickname = followerNickname;
        this.followerProfileImageUrl = followerProfileImageUrl;
        this.followingUserId = followingUserId;
    }

    @Override
    public Long recipientUserId() {
        return followingUserId;
    }

    @Override
    public String toEventType() {
        return "FOLLOW_CREATED";
    }

    @Override
    public NotificationCategory category() {
        return NotificationCategory.FOLLOW;
    }

    @Override
    public NotificationActor actor() {
        return new NotificationActor(followerUserId, followerNickname, followerProfileImageUrl);
    }

    @Override
    public NotificationTarget target() {
        return new NotificationTarget("USER", followingUserId);
    }
}
