package com.example.toyauth.app.email.service;

import com.example.toyauth.app.email.domain.EmailSendHistory;
import com.example.toyauth.app.email.domain.EmailSendType;
import com.example.toyauth.app.email.repository.EmailSendHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이메일 발송 이력 기록 전용 서비스
 *
 * - 호출 측 트랜잭션과 분리하기 위한 별도 빈
 * - 비동기 스레드(EmailSender)에서도 호출되므로, 각 메서드가 자신의 짧은 트랜잭션을 가짐
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailSendHistoryService {

    private final EmailSendHistoryRepository historyRepository;

    /**
     * PENDING 상태 이력 생성 후 ID 반환
     */
    @Transactional
    public Long createPending(String email, EmailSendType type) {
        EmailSendHistory history = EmailSendHistory.builder()
            .email(email)
            .type(type)
            .build();
        return historyRepository.save(history).getId();
    }

    /**
     * 발송 성공 처리 (비동기 스레드에서 호출)
     */
    @Transactional
    public void markSuccess(Long historyId) {
        historyRepository.findById(historyId)
            .ifPresentOrElse(
                EmailSendHistory::markSuccess,
                () -> log.warn("[history] markSuccess: id={} 미존재", historyId)
            );
    }

    /**
     * 발송 최종 실패 처리 (비동기 스레드에서 호출)
     */
    @Transactional
    public void markFailed(Long historyId, String errorMessage, int retryCount) {
        historyRepository.findById(historyId)
            .ifPresentOrElse(
                h -> h.markFailed(errorMessage, retryCount),
                () -> log.warn("[history] markFailed: id={} 미존재", historyId)
            );
    }
}
