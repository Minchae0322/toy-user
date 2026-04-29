package com.example.toyauth.app.email.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 이메일 발송 이력 (audit/디버깅용)
 *
 * - 인증 코드 자체는 저장하지 않음 (보안)
 * - 발송 시도마다 1행 INSERT, 비동기 처리 결과로 status/error_message/completed_at 업데이트
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@DynamicUpdate
@DynamicInsert
@Entity
@Table(
    name = "tb_email_send_history",
    indexes = {
        @Index(name = "idx_email_requested",  columnList = "email, requested_at"),
        @Index(name = "idx_status_requested", columnList = "status, requested_at")
    }
)
public class EmailSendHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    @Comment("수신자 이메일")
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    @Comment("발송 유형 (VERIFICATION, PASSWORD_RESET ...)")
    private EmailSendType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Comment("발송 상태 (PENDING, SUCCESS, FAILED)")
    private EmailSendStatus status;

    @Column(nullable = false)
    @Comment("재시도 횟수 (최종 결과 기준)")
    private int retryCount;

    @Column(columnDefinition = "TEXT")
    @Comment("실패 시 에러 메시지")
    private String errorMessage;

    @Column(name = "requested_at", nullable = false, updatable = false)
    @Comment("발송 요청 시각")
    private LocalDateTime requestedAt;

    @Column(name = "completed_at")
    @Comment("발송 완료/실패 시각")
    private LocalDateTime completedAt;

    @PrePersist
    protected void onCreate() {
        if (this.requestedAt == null) {
            this.requestedAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = EmailSendStatus.PENDING;
        }
    }

    /**
     * 발송 성공 처리
     */
    public void markSuccess() {
        this.status = EmailSendStatus.SUCCESS;
        this.completedAt = LocalDateTime.now();
    }

    /**
     * 발송 최종 실패 처리
     */
    public void markFailed(String errorMessage, int retryCount) {
        this.status = EmailSendStatus.FAILED;
        this.errorMessage = truncate(errorMessage, 1000);
        this.retryCount = retryCount;
        this.completedAt = LocalDateTime.now();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
