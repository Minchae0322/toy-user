package com.example.toyauth.app.notification.event;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.NotificationReferenceType;
import com.example.toyauth.app.notification.domain.NotificationType;
import com.example.toyauth.app.notification.kafka.dto.KafkaNotificationDto;
import com.example.toyauth.app.user.domain.User;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 팔로우 발생 알림 이벤트.
 *
 * <p>recipient = 팔로우 받은 사람, actor = 팔로우 한 사람.
 * referenceType=USER + referenceId=actor → 클라이언트는 actor 의 피드 페이지로 딥링크.
 *
 * <p>actorProfileImageUrl 은 페이로드에 싣지 않는다 — 클라이언트 알림 리스트 UI 가
 * userId 만으로 user API 에서 프로필을 조달하면 충분하고, 발행 시점 N+1 비용도 회피.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class FollowCreatedNotificationEvent extends UserNotificationEvent {

    private final Long followerUserId;
    private final String followerNickname;
    private final Long followingUserId;

    public static FollowCreatedNotificationEvent from(Follow follow) {
        User follower = follow.getFollower();
        User following = follow.getFollowing();
        return new FollowCreatedNotificationEvent(
            follower.getId(),
            follower.getNickname(),
            following.getId()
        );
    }

    @Override
    public KafkaNotificationDto toKafkaDto() {
        NotificationType type = NotificationType.FOLLOW;
        return KafkaNotificationDto.builder()
            .userId(followingUserId)
            .type(type)
            .title(type.getTitle())
            .content(type.formatContent(followerNickname))
            .referenceId(String.valueOf(followerUserId))
            .referenceType(NotificationReferenceType.USER)
            .actionUrl("/user/" + followerUserId + "/feeds")
            .channels(List.of(NotificationChannel.IN_APP, NotificationChannel.PUSH))
            .actorId(followerUserId)
            .actorNickname(followerNickname)
            .build();
    }
}
