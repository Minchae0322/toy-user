package com.example.toyauth.app.user.service;

import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.user.repository.UserRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.mail.SimpleMailMessage;

@Service
@RequiredArgsConstructor
public class EmailVerificationService {
    private final RedisTemplate<String, String> redisTemplate;
    private final JavaMailSender mailSender;
    private final UserRepository userRepository;

    // Redis Key Prefix
    private static final String CODE_PREFIX = "email:verify:code:";
    private static final String ATTEMPT_PREFIX = "email:verify:attempt:";
    private static final String SEND_COUNT_PREFIX = "email:send:count:";

    // 설정값
    private static final Duration CODE_EXPIRATION = Duration.ofMinutes(5);
    private static final Duration ATTEMPT_EXPIRATION = Duration.ofMinutes(10);
    private static final Duration SEND_COUNT_EXPIRATION = Duration.ofHours(1);

    private static final int CODE_LENGTH = 6;
    private static final int MAX_ATTEMPTS = 5;        // 인증 시도 최대 5회
    private static final int MAX_SEND_COUNT = 5;      // 1시간 내 발송 최대 5회

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * 이메일 인증 코드 생성 및 전송
     */
    public void sendVerificationCode(String email) {
        boolean userExist = userRepository.existsByEmail(email);
        if(userExist) {
            throw new RestApiException(UserErrorCode.EMAIL_ALREADY_EXISTS);
        }

        validateEmailSent(email);

        String code = generateVerificationCode();

        setVerificationCode(email, code);
        sendEmail(email, code);

        increaseSendCount(email);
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
     * 랜덤 6자리 인증 코드 생성
     */
    private String generateVerificationCode() {
        return String.format("%06d", RANDOM.nextInt(1000000));
    }

    /**
     * 이메일 전송
     */
    private void sendEmail(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(email);
        message.setSubject("비밀번호 변경을 위한 인증 코드");
        message.setText("인증 코드: " + code + " (5분 내에 입력하세요)");
        mailSender.send(message);
    }
}
