package com.example.toyauth.app.user.service;

import com.example.toyauth.app.email.domain.EmailSendType;
import com.example.toyauth.app.email.service.EmailSendHistoryService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.retry.support.RetrySynchronizationManager;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailSender {

    private static final String FROM_DISPLAY_NAME = "요거뜨(Yogurtte)";

    private final JavaMailSender mailSender;
    private final RedisTemplate<String, String> redisTemplate;
    private final EmailSendHistoryService emailSendHistoryService;

    @Value("${spring.mail.username}")
    private String mailUsername;

    /**
     * 인증 코드 메일 비동기 발송
     * - 일시적 SMTP 장애에 대비해 1s, 2s, 4s 백오프로 최대 3회 재시도
     * - Spring 프록시 self-invocation 회피를 위해 별도 빈으로 분리됨
     * - type에 따라 제목/본문 분기 (VERIFICATION / PASSWORD_RESET)
     * - 성공 시 history 상태를 SUCCESS로 업데이트
     *
     * @param historyId 호출 측에서 미리 INSERT 한 PENDING 이력의 PK
     * @param type      메일 유형 (제목/본문 분기 + 실패 시 Redis 롤백 키 분기)
     */
    @Async("mailExecutor")
    @Retryable(
        retryFor = MailException.class,
        maxAttempts = 3,
        backoff = @Backoff(delay = 1000, multiplier = 2)
    )
    public void sendVerificationCodeAsync(String email, String code, Long historyId, EmailSendType type) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(new InternetAddress(mailUsername, FROM_DISPLAY_NAME, "UTF-8"));
            helper.setTo(email);
            helper.setSubject(subjectOf(type));
            helper.setText(bodyOf(type, code), false);
        } catch (MessagingException | UnsupportedEncodingException e) {
            // MimeMessageHelper 의 라이브러리 예외를 Spring 의 MailException 계층으로 통일 →
            // @Retryable / @Recover 가 동일하게 처리한다.
            throw new MailSendException("메일 메시지 생성 실패", e);
        }
        mailSender.send(message);

        // 발송 성공 → history SUCCESS 처리
        emailSendHistoryService.markSuccess(historyId);
        log.info("[이메일 발송 성공] type={}, email={}, historyId={}", type, email, historyId);
    }

    /**
     * 재시도 후 최종 실패 시 호출 — 시스템 책임이므로 사용자 페널티 롤백
     * - type에 따라 Redis 키(code, count, cooldown) 롤백
     * - history FAILED 처리 + error_message 기록
     *
     * NOTE: Spring Retry가 리플렉션으로 호출하므로 IDE는 "unused"로 표시함 (정상)
     */
    @Recover
    @SuppressWarnings("unused")
    public void recoverSendVerificationCode(MailException e, String email, String code, Long historyId, EmailSendType type) {
        log.error("[이메일 발송 최종 실패] type={}, email={}, historyId={} - 시스템 책임으로 롤백", type, email, historyId, e);

        // type별 Redis 롤백
        switch (type) {
            case VERIFICATION -> rollbackVerification(email);
            case PASSWORD_RESET -> rollbackPasswordReset(email);
        }

        // history FAILED 처리 (실제 시도 횟수는 RetryContext에서 조회)
        int retryCount = currentRetryCount();
        emailSendHistoryService.markFailed(historyId, e.getMessage(), retryCount);
    }

    /**
     * 회원가입 인증 흐름의 Redis 상태 롤백
     */
    private void rollbackVerification(String email) {
        redisTemplate.delete(EmailVerificationService.CODE_PREFIX + email);
        redisTemplate.delete(EmailVerificationService.COOLDOWN_PREFIX + email);
        decrementCount(EmailVerificationService.SEND_COUNT_PREFIX + email);
    }

    /**
     * 비밀번호 재설정 흐름의 Redis 상태 롤백
     */
    private void rollbackPasswordReset(String email) {
        redisTemplate.delete(PasswordResetService.CODE_PREFIX + email);
        redisTemplate.delete(PasswordResetService.COOLDOWN_PREFIX + email);
        decrementCount(PasswordResetService.SEND_COUNT_PREFIX + email);
    }

    /**
     * 발송 카운트 -1, 음수가 되면 키 삭제 (TTL 만료 직후 decrement로 인한 키 누수 방지)
     */
    private void decrementCount(String countKey) {
        Long newCount = redisTemplate.opsForValue().decrement(countKey);
        if (newCount != null && newCount <= 0) {
            redisTemplate.delete(countKey);
        }
    }

    private String subjectOf(EmailSendType type) {
        return switch (type) {
            case VERIFICATION   -> "회원가입을 위한 이메일 인증 코드";
            case PASSWORD_RESET -> "비밀번호 재설정 인증 코드";
        };
    }

    private String bodyOf(EmailSendType type, String code) {
        return switch (type) {
            case VERIFICATION   -> "회원가입 인증 코드: " + code + " (5분 내에 입력하세요)";
            case PASSWORD_RESET -> "비밀번호 재설정 인증 코드: " + code + " (5분 내에 입력하세요)";
        };
    }

    /**
     * 현재 RetryContext의 시도 횟수 (없으면 0)
     */
    private int currentRetryCount() {
        return RetrySynchronizationManager.getContext() == null
            ? 0
            : RetrySynchronizationManager.getContext().getRetryCount();
    }
}
