package com.example.toyauth.app.user.fcm.domain;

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
import java.time.LocalDateTime;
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
 * 사용자 디바이스의 FCM 푸시 토큰.
 *
 * <p>한 사용자가 여러 디바이스(폰, 태블릿, 웹 등)에서 동시에 알림을 받을 수 있도록
 * user 1 : N device 구조로 관리한다.</p>
 *
 * <h3>식별 키 정책</h3>
 * <ul>
 *   <li>{@code (user_id, device_id)} UNIQUE — 한 사용자가 같은 디바이스에 두 개의 row 를 갖지 못하도록 막는 자연키.
 *       토큰은 갱신될 수 있어도 device_id 는 안정적이므로 row 단위 갱신을 정확하게 처리할 수 있다.</li>
 *   <li>{@code token} UNIQUE — FCM 토큰은 (디바이스+앱) 단위로 유일. 같은 토큰이 두 row 에 살아있을 수 없다
 *       (계정 전환 등으로 충돌 시 기존 row 를 정리한다).</li>
 * </ul>
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@DynamicInsert
@DynamicUpdate
@EntityListeners(AuditingEntityListener.class)
@Entity
@Table(
    name = "tb_fcm_token",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_fcm_token_user_device", columnNames = {"user_id", "device_id"}),
        @UniqueConstraint(name = "uk_fcm_token_token", columnNames = {"token"})
    },
    indexes = {
        @Index(name = "idx_fcm_token_user_id", columnList = "user_id")
    }
)
public class FcmToken extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(nullable = false)
    private Long id;

    @Column(name = "user_id", nullable = false)
    @Comment("토큰 소유자 (tb_user.id)")
    private Long userId;

    @Column(name = "device_id", nullable = false, length = 64)
    @Comment("클라이언트가 발급/보존하는 디바이스 식별자 (UUID 등)")
    private String deviceId;

    @Column(nullable = false, length = 512)
    @Comment("FCM 발급 토큰 — 갱신 가능하지만 동시점에는 유일")
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Comment("플랫폼 (ANDROID, IOS, WEB)")
    private FcmTokenPlatform platform;

    @Column(name = "last_used_at", nullable = false)
    @Comment("마지막 발송 성공/등록 시각 — 비활성 토큰 정리 배치용")
    private LocalDateTime lastUsedAt;

    /**
     * 같은 디바이스에서 토큰이 갱신된 경우 호출.
     *
     * @param newToken FCM 이 새로 발급한 토큰
     * @param now      갱신 시각 (= 발송 성공 또는 등록 시각)
     */
    public void renewToken(String newToken, LocalDateTime now) {
        this.token = newToken;
        this.lastUsedAt = now;
    }

    /**
     * 발송 성공 등으로 사용 시각만 갱신.
     */
    public void touch(LocalDateTime now) {
        this.lastUsedAt = now;
    }

    /**
     * 같은 토큰이 다른 사용자/디바이스에 살아있던 경우, 토큰 충돌을 해소하기 위해 row 의 소유권을 이전.
     */
    public void transferOwnership(Long newUserId, String newDeviceId, LocalDateTime now) {
        this.userId = newUserId;
        this.deviceId = newDeviceId;
        this.lastUsedAt = now;
    }
}
