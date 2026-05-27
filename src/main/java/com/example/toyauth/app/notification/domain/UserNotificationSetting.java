package com.example.toyauth.app.notification.domain;

import com.example.toyauth.app.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 사용자 알림 수신 설정.
 *
 * <p>(userId, category, channel) row 단위로 ON/OFF 를 관리한다.
 * row 가 존재하지 않으면 "ON" 으로 간주하는 default 정책이므로,
 * 회원가입 시 기본 row seed 는 하지 않는다 — 사용자가 OFF 로 토글할 때만 row 가 생긴다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@DynamicUpdate
@DynamicInsert
@EntityListeners(AuditingEntityListener.class)
@Entity
@Table(
    name = "tb_user_notification_setting",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_user_notification_setting",
            columnNames = {"user_id", "category", "channel"}
        )
    },
    indexes = {
        @Index(name = "idx_user_notification_setting_user", columnList = "user_id")
    }
)
public class UserNotificationSetting extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(nullable = false, unique = true)
    private Long id;

    @Column(name = "user_id", nullable = false)
    @Comment("알림 수신자 userId")
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Comment("알림 카테고리 (FOLLOW/COMMENT/LIKE/MENTION/CHAT/BATTLE/MARKETING)")
    private NotificationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Comment("알림 발송 채널 (IN_APP/WEBSOCKET/PUSH)")
    private NotificationChannel channel;

    @Column(nullable = false)
    @Comment("알림 수신 여부 (false 일 때만 차단, row 자체가 없으면 ON 으로 간주)")
    private boolean enabled;

    /**
     * 사용자 토글 결과를 반영한다.
     */
    public void changeEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
