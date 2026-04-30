package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.kafka.dto.NotificationActor;
import com.example.toyauth.app.notification.kafka.dto.NotificationTarget;
import com.example.toyauth.app.user.domain.User;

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

    private FollowCreatedNotificationEvent(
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

    /**
     * {@link Follow} 엔티티로부터 이벤트 생성.
     *
     * <p>엔티티 → 이벤트 매핑 책임을 호출자(서비스 코드)가 아닌 이벤트 자체로 옮긴다 —
     * Follow / User 필드가 추가/리네임 되어도 영향 범위가 이 클래스 안으로 갇힌다.
     *
     * <p>{@code followerProfileImageUrl} 은 외부 조회(첨부파일)가 필요하므로 호출자가 미리
     * 조회해서 전달한다 — 이벤트 클래스가 repository 의존성을 갖지 않도록 한다.
     */
    public static FollowCreatedNotificationEvent from(Follow follow, String followerProfileImageUrl) {
        User follower = follow.getFollower();
        User following = follow.getFollowing();
        return new FollowCreatedNotificationEvent(
            follower.getId(),
            follower.getNickname(),
            followerProfileImageUrl,
            following.getId()
        );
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
