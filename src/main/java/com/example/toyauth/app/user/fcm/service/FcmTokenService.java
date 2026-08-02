package com.example.toyauth.app.user.fcm.service;

import com.example.toyauth.app.notification.event.FcmTokenChangedEvent;
import com.example.toyauth.app.user.fcm.controller.dto.FcmTokenRequest;
import com.example.toyauth.app.user.fcm.domain.FcmToken;
import com.example.toyauth.app.user.fcm.repository.FcmTokenRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FCM 토큰 등록/갱신/삭제 도메인 서비스.
 *
 * <p>chat-service 와 같은 푸시 발송 주체는 자기 측 토큰 카피본을 보고 발송하므로,
 * 토큰 상태가 바뀔 때마다 {@link FcmTokenChangedEvent} 를 Spring
 * {@link ApplicationEventPublisher} 로 발행한다. AFTER_COMMIT 단계에서
 * {@code FcmTokenKafkaPublisher} 가 받아 compacted topic({@code user.fcm-tokens}) 으로
 * 동기화 메시지를 송출한다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class FcmTokenService {

    private final FcmTokenRepository fcmTokenRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * FCM 토큰 등록 또는 갱신 (UPSERT).
     *
     * <p>처리 분기 (위에서부터 첫 매칭에서 종료):</p>
     * <ol>
     *   <li>(user, device) 매칭 row 가 있으면 → 같은 디바이스의 토큰 갱신/터치</li>
     *   <li>같은 토큰이 다른 row 에 살아있으면 → 그 row 의 소유권을 이전 (계정 전환 등)</li>
     *   <li>둘 다 없으면 → 신규 INSERT</li>
     * </ol>
     *
     * <p>동기화 이벤트 발행 정책 — 분기마다 다름. 각 헬퍼 메서드 javadoc 참고.</p>
     *
     * @param userId  토큰을 등록하는 사용자 id
     * @param request 토큰/디바이스/플랫폼 정보
     */
    public void register(Long userId, FcmTokenRequest.Register request) {
        LocalDateTime now = LocalDateTime.now();

        // 같은 디바이스의 기존 row → 갱신으로 처리
        Optional<FcmToken> byDevice = fcmTokenRepository.findByUserIdAndDeviceId(userId, request.getDeviceId());
        if (byDevice.isPresent()) {
            renewOrTouch(byDevice.get(), request.getToken(), now);
            return;
        }

        // 같은 토큰이 다른 row 에 살아있으면 소유권 이전
        Optional<FcmToken> byToken = fcmTokenRepository.findByToken(request.getToken());
        if (byToken.isPresent()) {
            transferOwnership(byToken.get(), userId, request.getDeviceId(), now);
            return;
        }

        // 신규 INSERT + 활성 이벤트 발행
        FcmToken saved = fcmTokenRepository.save(FcmToken.builder()
            .userId(userId)
            .deviceId(request.getDeviceId())
            .token(request.getToken())
            .platform(request.getPlatform())
            .lastUsedAt(now)
            .build());
        publishActivated(saved, now);
    }

    /**
     * 같은 디바이스 row 의 토큰을 갱신하거나 사용 시각만 터치.
     *
     * <p>이벤트 발행 정책:</p>
     * <ul>
     *   <li>토큰이 같으면 → touch 만 하고 이벤트는 발행하지 않는다 (값 변화 없음).</li>
     *   <li>토큰이 다르면 → token UNIQUE 충돌 row 를 먼저 비우고(있다면 그 row 비활성 이벤트 발행)
     *       → renewToken → 활성 이벤트 발행.</li>
     * </ul>
     */
    private void renewOrTouch(FcmToken existing, String newToken, LocalDateTime now) {
        if (existing.getToken().equals(newToken)) {
            existing.touch(now);
            return;
        }

        // 다른 row 가 새 토큰을 점유하고 있으면 UNIQUE 충돌 → 먼저 정리 + 그 키 비활성 이벤트 발행
        fcmTokenRepository.findByToken(newToken)
            .filter(other -> !other.getId().equals(existing.getId()))
            .ifPresent(other -> {
                fcmTokenRepository.delete(other);
                publishDeactivated(other, now);
            });

        existing.renewToken(newToken, now);
        publishActivated(existing, now);
    }

    /**
     * 같은 토큰을 다른 (user, device) 가 가지고 있던 경우 소유권을 새 (user, device) 로 이전.
     *
     * <p>이벤트 발행 정책: 옛 키 비활성 1개 + 새 키 활성 1개 (총 2개).</p>
     */
    private void transferOwnership(FcmToken stranger, Long newUserId, String newDeviceId,
        LocalDateTime now) {
        // 변경 전 정보를 먼저 캡처 — entity 갱신 후에는 옛 키를 알 수 없다
        Long oldUserId = stranger.getUserId();
        String oldDeviceId = stranger.getDeviceId();

        log.info("[fcm] 토큰 소유권 이전 - userId={}, deviceId={} → newUserId={}, newDeviceId={}",
            oldUserId, oldDeviceId, newUserId, newDeviceId);
        stranger.transferOwnership(newUserId, newDeviceId, now);

        // 옛 키 비활성 (chat-service 가 옛 카피본 제거)
        eventPublisher.publishEvent(FcmTokenChangedEvent.deactivated(
            oldUserId, oldDeviceId, stranger.getToken(), stranger.getPlatform(), now
        ));
        // 새 키 활성
        publishActivated(stranger, now);
    }

    /**
     * 토큰 삭제 (로그아웃, 알림 거부 등).
     *
     * <p>본인 소유 토큰에 한해 삭제한다. 이미 없거나 다른 사용자의 토큰이면 멱등하게 무시(이벤트도 미발행)
     * — 클라이언트 재시도를 안전하게 만들기 위함.</p>
     *
     * <p>{@code deleteByUserIdAndToken} 같은 단일 쿼리 대신 row 를 먼저 조회하는 이유:
     * 동기화 이벤트 페이로드의 deviceId/platform 이 entity 에 있어야 하기 때문.</p>
     *
     * @param userId  요청 사용자 id
     * @param request 삭제할 토큰
     */
    public void unregister(Long userId, FcmTokenRequest.Unregister request) {
        LocalDateTime now = LocalDateTime.now();

        Optional<FcmToken> existing = fcmTokenRepository.findByUserIdAndToken(userId, request.getToken());
        if (existing.isEmpty()) {
            log.debug("[fcm] 삭제 대상 없음 - userId={}", userId);
            return;
        }

        FcmToken target = existing.get();
        fcmTokenRepository.delete(target);
        publishDeactivated(target, now);
    }

    private void publishActivated(FcmToken entity, LocalDateTime now) {
        eventPublisher.publishEvent(FcmTokenChangedEvent.activated(
            entity.getUserId(), entity.getDeviceId(), entity.getToken(), entity.getPlatform(), now
        ));
    }

    private void publishDeactivated(FcmToken entity, LocalDateTime now) {
        eventPublisher.publishEvent(FcmTokenChangedEvent.deactivated(
            entity.getUserId(), entity.getDeviceId(), entity.getToken(), entity.getPlatform(), now
        ));
    }
}
