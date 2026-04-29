package com.example.toyauth.app.user.service;

import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.email.domain.EmailSendType;
import com.example.toyauth.app.email.service.EmailSendHistoryService;
import com.example.toyauth.app.user.controller.dto.UserSignRequest.VerifyCodeRequest;
import com.example.toyauth.app.user.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailVerificationService {
    private final RedisTemplate<String, String> redisTemplate;
    private final UserRepository userRepository;
    private final EmailSender emailSender;
    private final EmailSendHistoryService emailSendHistoryService;

    // Redis Key Prefix (EmailSender 롤백에서도 참조하므로 package-private)
    static final String CODE_PREFIX = "email:verify:code:";
    static final String SEND_COUNT_PREFIX = "email:send:count:";
    static final String COOLDOWN_PREFIX = "email:send:cooldown:";
    private static final String ATTEMPT_PREFIX = "email:verify:attempt:";
    private static final String TOKEN_PREFIX = "email:verify:token:";

    // 설정값
    private static final Duration CODE_EXPIRATION = Duration.ofMinutes(5);
    private static final Duration ATTEMPT_EXPIRATION = Duration.ofMinutes(10);
    private static final Duration SEND_COUNT_EXPIRATION = Duration.ofHours(1);
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration TOKEN_EXPIRATION = Duration.ofMinutes(10);

    private static final int CODE_LENGTH = 6;
    private static final int MAX_ATTEMPTS = 5;        // 인증 시도 최대 5회
    private static final int MAX_SEND_COUNT = 5;      // 1시간 내 발송 최대 5회

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 이메일 인증 코드 생성 및 전송 (메일 발송은 비동기)
     *
     * 트랜잭션을 메서드 단위로 묶지 않는 이유:
     * - history INSERT는 EmailSendHistoryService 내부 @Transactional에서 즉시 commit 되어야
     *   비동기 스레드에서 해당 row를 조회/업데이트할 수 있음.
     * - existsByEmail은 JpaRepository 자체 트랜잭션으로 처리됨.
     * - Redis 작업은 어차피 DB 트랜잭션과 무관.
     *
     * @param email 인증 코드를 받을 이메일 주소
     * @throws RestApiException 이메일이 이미 존재하거나, 쿨다운/발송 제한을 초과한 경우
     */
    public void sendVerificationCode(String email) {
        // 이메일 중복 확인
        if (userRepository.existsByEmail(email)) {
            throw new RestApiException(UserErrorCode.EMAIL_ALREADY_EXISTS);
        }

        // 60초 쿨다운 검증
        validateCooldown(email);

        // 발송 횟수 제한 검증 (1시간 내 5회)
        validateEmailSent(email);

        // 6자리 랜덤 인증 코드 생성
        String code = generateVerificationCode();

        // Redis 상태 선반영 (5분 TTL)
        setVerificationCode(email, code);

        // 발송 횟수 증가 (첫 발송 시 1시간 TTL 설정)
        increaseSendCount(email);

        // 쿨다운 키 설정 (60초 TTL)
        setCooldown(email);

        // 발송 이력 PENDING 상태로 INSERT (별도 트랜잭션에서 즉시 commit)
        Long historyId = emailSendHistoryService.createPending(email, EmailSendType.VERIFICATION);

        // 비동기 메일 발송 — 성공/실패 시 history 상태 업데이트, 실패 시 Redis 롤백
        emailSender.sendVerificationCodeAsync(email, code, historyId, EmailSendType.VERIFICATION);
    }

    public String verifyCode(VerifyCodeRequest request) {
        try {
            validateAttemptLimit(request.email());
        } catch (RestApiException e) {
            log.error("[이메일 인증] 이메일 코드 인증 5회 실패 {}", request.email());
            removeCodeAndAttempt(request.email());
            throw e;
        }

        verifyCode(request.email(), request.code());
        String token = generateVerificationToken(request.email());

        removeCodeAndAttempt(request.email());

        return token;
    }

    public void validateUserSignupToken(String email, String token) {
        String key = TOKEN_PREFIX + email;
        String savedToken = redisTemplate.opsForValue().get(key);

        if (savedToken == null) {
            throw new RestApiException(UserErrorCode.EMAIL_TOKEN_INFO_NOT_EXIST);
        }

        if(!savedToken.equals(token)) {
            throw new RestApiException(UserErrorCode.EMAIL_NOT_VERIFIED);
        }
    }

    private void setVerificationCode(String email, String code) {
        String key = CODE_PREFIX + email;
        redisTemplate.opsForValue().set(key, code, CODE_EXPIRATION);
    }

    private void increaseSendCount(String email) {
        String key = SEND_COUNT_PREFIX + email;
        Long updatedValue = redisTemplate.opsForValue().increment(key);

        if (updatedValue != null && updatedValue == 1) {
            redisTemplate.expire(key, SEND_COUNT_EXPIRATION);
        }
    }

    private void setCooldown(String email) {
        String key = COOLDOWN_PREFIX + email;
        redisTemplate.opsForValue().set(key, "1", SEND_COOLDOWN);
    }

    private void increaseAttemptCount(String email) {
        String key = ATTEMPT_PREFIX + email;
        Long updatedValue = redisTemplate.opsForValue().increment(key);

        if (updatedValue != null && updatedValue == 1) {
            redisTemplate.expire(key, ATTEMPT_EXPIRATION);
        }

    }

    /**
     * 쿨다운 검증 (마지막 발송 후 60초 이내 재발송 차단)
     */
    private void validateCooldown(String email) {
        String key = COOLDOWN_PREFIX + email;
        if (redisTemplate.hasKey(key)) {
            throw new RestApiException(UserErrorCode.SEND_COOLDOWN_NOT_EXPIRED);
        }
    }

    private void validateEmailSent(String email) {
        String key = SEND_COUNT_PREFIX + email;

        int sendCount = Optional.ofNullable(redisTemplate.opsForValue().get(key))
            .map(Integer::parseInt)
            .orElse(0);

        if(sendCount >= MAX_SEND_COUNT) {
            throw new RestApiException(UserErrorCode.SEND_LIMIT_EXCEEDED);
        }
    }

    /**
     * 인증 시도 횟수 제한 검증
     */
    private void validateAttemptLimit(String email) {
        String key = ATTEMPT_PREFIX + email;
        int attemptCount = Optional.ofNullable(redisTemplate.opsForValue().get(key))
            .map(Integer::parseInt)
            .orElse(0);

        if (attemptCount >= MAX_ATTEMPTS) {
            throw new RestApiException(UserErrorCode.VERIFY_ATTEMPT_EXCEEDED);
        }
    }

    private void removeCodeAndAttempt(String email) {
        String codeKey = CODE_PREFIX + email;
        redisTemplate.delete(codeKey);

        String attemptKey = ATTEMPT_PREFIX + email;
        redisTemplate.delete(attemptKey);
    }

    private void verifyCode(String email, String code) {
        String key = CODE_PREFIX + email;
        String verifiedCode = redisTemplate.opsForValue().get(key);

        if (verifiedCode == null) {
            throw new RestApiException(UserErrorCode.VERIFICATION_CODE_EXPIRED);
        }

        if(verifiedCode.equals(code)) {
            return;
        }

        increaseAttemptCount(email);
        throw new RestApiException(UserErrorCode.VERIFICATION_CODE_MISMATCH);
    }

    /**
     * 일회용 인증 토큰 생성
     */
    private String generateVerificationToken(String email) {
        String token = UUID.randomUUID().toString();
        String key = TOKEN_PREFIX + email;

        // 토큰에 이메일 저장 (10분 TTL)
        redisTemplate.opsForValue().set(key, token, TOKEN_EXPIRATION);

        log.info("[이메일 인증] 인증 토큰 생성: {} → {}", email, token);
        return token;
    }

    /**
     * 랜덤 6자리 인증 코드 생성
     */
    private String generateVerificationCode() {
        return String.format("%06d", RANDOM.nextInt(1000000));
    }
}
