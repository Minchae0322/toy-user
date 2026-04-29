package com.example.toyauth.app.user.service;

import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.email.domain.EmailSendType;
import com.example.toyauth.app.email.service.EmailSendHistoryService;
import com.example.toyauth.app.user.controller.dto.UserEncodeDto;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 비밀번호 재설정 서비스
 *
 * 회원가입 인증과 별개의 정책/키 스페이스를 사용:
 * - Redis prefix: password:reset:* (회원가입 토큰과 충돌/우회 방지)
 * - 이메일 enumeration 방지: 미가입 이메일도 200 OK + 메일만 안 보냄
 * - 메일 발송/재시도/history 기록은 EmailSender, EmailSendHistoryService 재사용
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetService {

    private final RedisTemplate<String, String> redisTemplate;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final EmailSendHistoryService emailSendHistoryService;

    // Redis Key Prefix (EmailSender 롤백에서도 참조하므로 package-private)
    static final String CODE_PREFIX = "password:reset:code:";
    static final String SEND_COUNT_PREFIX = "password:reset:count:";
    static final String COOLDOWN_PREFIX = "password:reset:cooldown:";
    private static final String ATTEMPT_PREFIX = "password:reset:attempt:";
    private static final String TOKEN_PREFIX = "password:reset:token:";

    // 설정값 (회원가입 인증과 동일 정책)
    private static final Duration CODE_EXPIRATION = Duration.ofMinutes(5);
    private static final Duration ATTEMPT_EXPIRATION = Duration.ofMinutes(10);
    private static final Duration SEND_COUNT_EXPIRATION = Duration.ofHours(1);
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration TOKEN_EXPIRATION = Duration.ofMinutes(10);

    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SEND_COUNT = 5;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 비밀번호 재설정 인증 코드 발송
     *
     * 보안: 이메일 가입 여부와 무관하게 200 OK 반환 (enumeration 방지)
     * - 가입 사용자: 코드 생성/Redis 저장/메일 비동기 발송
     * - 미가입/비활성 사용자: Redis/메일 작업 skip, 로그만 남김
     *
     * 단, 쿨다운/발송제한은 가입 사용자에 대해서만 검증 (미가입은 어차피 메일 안 감)
     */
    public void sendResetCode(String email) {
        Optional<User> userOpt = userRepository.findByEmailAndActivated(email, true);

        if (userOpt.isEmpty()) {
            log.info("[비번 재설정] 미가입/비활성 이메일 요청 — 무음 처리: email={}", email);
            return;
        }

        // 60초 쿨다운 검증
        validateCooldown(email);

        // 발송 횟수 제한 검증 (1시간 내 5회)
        validateEmailSent(email);

        // 6자리 랜덤 인증 코드 생성
        String code = generateVerificationCode();

        // Redis 상태 선반영 (5분 TTL)
        setVerificationCode(email, code);

        // 발송 횟수 증가 (첫 발송 시 1시간 TTL)
        increaseSendCount(email);

        // 쿨다운 키 설정 (60초 TTL)
        setCooldown(email);

        // 발송 이력 PENDING INSERT (별도 트랜잭션에서 즉시 commit)
        Long historyId = emailSendHistoryService.createPending(email, EmailSendType.PASSWORD_RESET);

        // 비동기 메일 발송
        emailSender.sendVerificationCodeAsync(email, code, historyId, EmailSendType.PASSWORD_RESET);
    }

    /**
     * 인증 코드 검증 후 일회용 재설정 토큰 발급
     */
    public String verifyResetCode(String email, String code) {
        try {
            validateAttemptLimit(email);
        } catch (RestApiException e) {
            log.error("[비번 재설정] 인증 5회 실패 email={}", email);
            removeCodeAndAttempt(email);
            throw e;
        }

        verifyCode(email, code);
        String token = generateResetToken(email);

        removeCodeAndAttempt(email);
        return token;
    }

    /**
     * 재설정 토큰 검증 + 비밀번호 변경
     *
     * - 토큰은 1회용: 검증 성공 시 즉시 삭제
     * - 사용자 미존재 시 USER_NOT_FOUND (이 시점엔 토큰을 가진 호출자이므로 enumeration 우려 없음)
     */
    @Transactional
    public void resetPassword(String email, String token, String newPassword) {
        validateResetToken(email, token);

        User user = userRepository.findByEmailAndActivated(email, true)
            .orElseThrow(() -> new RestApiException(UserErrorCode.USER_NOT_FOUND));

        UserEncodeDto encodeDto = UserEncodeDto.builder()
            .encryptedPassword(passwordEncoder.encode(newPassword))
            .build();
        user.encode(encodeDto);

        // 토큰 즉시 폐기 (재사용 방지)
        redisTemplate.delete(TOKEN_PREFIX + email);

        log.info("[비번 재설정] 완료 email={}, userId={}", email, user.getId());
    }

    // === private helpers ===

    private void setVerificationCode(String email, String code) {
        redisTemplate.opsForValue().set(CODE_PREFIX + email, code, CODE_EXPIRATION);
    }

    private void increaseSendCount(String email) {
        String key = SEND_COUNT_PREFIX + email;
        Long updated = redisTemplate.opsForValue().increment(key);
        if (updated != null && updated == 1) {
            redisTemplate.expire(key, SEND_COUNT_EXPIRATION);
        }
    }

    private void setCooldown(String email) {
        redisTemplate.opsForValue().set(COOLDOWN_PREFIX + email, "1", SEND_COOLDOWN);
    }

    /**
     * 쿨다운 검증 (마지막 발송 후 60초 이내 재발송 차단)
     */
    private void validateCooldown(String email) {
        if (Boolean.TRUE.equals(redisTemplate.hasKey(COOLDOWN_PREFIX + email))) {
            throw new RestApiException(UserErrorCode.SEND_COOLDOWN_NOT_EXPIRED);
        }
    }

    private void validateEmailSent(String email) {
        int sendCount = Optional.ofNullable(redisTemplate.opsForValue().get(SEND_COUNT_PREFIX + email))
            .map(Integer::parseInt)
            .orElse(0);

        if (sendCount >= MAX_SEND_COUNT) {
            throw new RestApiException(UserErrorCode.SEND_LIMIT_EXCEEDED);
        }
    }

    /**
     * 인증 시도 횟수 제한 검증
     */
    private void validateAttemptLimit(String email) {
        int attemptCount = Optional.ofNullable(redisTemplate.opsForValue().get(ATTEMPT_PREFIX + email))
            .map(Integer::parseInt)
            .orElse(0);

        if (attemptCount >= MAX_ATTEMPTS) {
            throw new RestApiException(UserErrorCode.VERIFY_ATTEMPT_EXCEEDED);
        }
    }

    private void increaseAttemptCount(String email) {
        String key = ATTEMPT_PREFIX + email;
        Long updated = redisTemplate.opsForValue().increment(key);
        if (updated != null && updated == 1) {
            redisTemplate.expire(key, ATTEMPT_EXPIRATION);
        }
    }

    private void verifyCode(String email, String code) {
        String saved = redisTemplate.opsForValue().get(CODE_PREFIX + email);

        if (saved == null) {
            throw new RestApiException(UserErrorCode.VERIFICATION_CODE_EXPIRED);
        }

        if (saved.equals(code)) {
            return;
        }

        increaseAttemptCount(email);
        throw new RestApiException(UserErrorCode.VERIFICATION_CODE_MISMATCH);
    }

    private void removeCodeAndAttempt(String email) {
        redisTemplate.delete(CODE_PREFIX + email);
        redisTemplate.delete(ATTEMPT_PREFIX + email);
    }

    /**
     * 일회용 비번 재설정 토큰 생성 (10분 TTL)
     */
    private String generateResetToken(String email) {
        String token = UUID.randomUUID().toString();
        redisTemplate.opsForValue().set(TOKEN_PREFIX + email, token, TOKEN_EXPIRATION);
        log.info("[비번 재설정] 토큰 생성 email={}", email);
        return token;
    }

    /**
     * 재설정 토큰 검증 (없거나 불일치 시 PASSWORD_RESET_TOKEN_INVALID)
     */
    private void validateResetToken(String email, String token) {
        String saved = redisTemplate.opsForValue().get(TOKEN_PREFIX + email);
        if (saved == null || !saved.equals(token)) {
            throw new RestApiException(UserErrorCode.PASSWORD_RESET_TOKEN_INVALID);
        }
    }

    /**
     * 랜덤 6자리 인증 코드 생성
     */
    private String generateVerificationCode() {
        return String.format("%06d", RANDOM.nextInt(1000000));
    }
}
