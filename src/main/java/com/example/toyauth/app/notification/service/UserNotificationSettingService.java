package com.example.toyauth.app.notification.service;

import com.example.toyauth.app.external.controller.dto.NotificationSettingsExternalDto;
import com.example.toyauth.app.notification.controller.dto.NotificationSettingRequest;
import com.example.toyauth.app.notification.controller.dto.NotificationSettingResponse;
import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.UserNotificationSetting;
import com.example.toyauth.app.notification.event.NotificationSettingChangedEvent;
import com.example.toyauth.app.notification.repository.UserNotificationSettingRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용자 알림 설정 서비스.
 *
 * <p>핵심 정책:
 * <ul>
 *   <li>row 가 없는 조합 = ON (default ON). 사용자가 OFF 토글할 때만 row 생성.</li>
 *   <li>설정 변경 시 {@link NotificationSettingChangedEvent} 발행 → AFTER_COMMIT 단계에서 Kafka 동기화.</li>
 *   <li>발송 시점 필터링은 chat-service 책임 (자기 카피본 사용).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class UserNotificationSettingService {

    private final UserNotificationSettingRepository settingRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 사용자 알림 설정 전체 조회.
     *
     * <p>응답에 없는 (category, channel) 조합은 default ON 으로 클라이언트가 해석한다.
     */
    @Transactional(readOnly = true)
    public NotificationSettingResponse.ListResponse getSettings(Long userId) {
        List<UserNotificationSetting> settings = settingRepository.findAllByUserId(userId);
        return NotificationSettingResponse.ListResponse.of(userId, settings);
    }

    /**
     * 외부(chat-service 등) 시스템용 알림 설정 조회.
     *
     * <p>chat-service 카피본의 TTL 만료 / 미스 시 폴백 호출. 평소엔 Kafka compacted topic 으로
     * 카피본을 유지하므로 이 REST 는 부트스트랩/리커버리 용도. 응답에 없는 조합은 default ON 정책.
     */
    @Transactional(readOnly = true)
    public NotificationSettingsExternalDto getSettingsForExternal(Long userId) {
        List<UserNotificationSetting> settings = settingRepository.findAllByUserId(userId);
        return NotificationSettingsExternalDto.of(userId, settings);
    }

    /**
     * 외부 시스템용 다건 알림 설정 조회.
     *
     * <p>FCM 토큰 다건 조회와 달리 OFF row 가 없는 사용자도 응답에 포함한다 (settings: []).
     * "응답 누락" 과 "모두 ON" 을 호출자가 구분할 수 있어야 캐시-사이드 채우기에서 stale ON 이 안 남는다.
     */
    @Transactional(readOnly = true)
    public List<NotificationSettingsExternalDto> getSettingsForExternal(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        Map<Long, List<UserNotificationSetting>> grouped = settingRepository
            .findAllByUserIdIn(userIds).stream()
            .collect(Collectors.groupingBy(UserNotificationSetting::getUserId));

        return userIds.stream()
            .distinct()
            .map(uid -> NotificationSettingsExternalDto.of(
                uid, grouped.getOrDefault(uid, List.of())))
            .toList();
    }

    /**
     * 단건 설정 변경 (upsert).
     */
    public NotificationSettingResponse.Item updateOne(
        Long userId,
        NotificationSettingRequest.UpdateOne request
    ) {
        UserNotificationSetting entity = upsert(
            userId, request.category(), request.channel(), request.enabled());

        // AFTER_COMMIT 에서 Kafka 발행되도록 도메인 이벤트 발행
        publishChangedEvent(entity);

        return NotificationSettingResponse.Item.of(entity);
    }

    /**
     * 일괄 변경 — 설정 페이지에서 다수 항목을 한 번에 저장할 때 사용.
     *
     * <p>각 항목별로 이벤트를 발행하여 chat-service 가 카테고리/채널 단위로 캐시 갱신.
     */
    public NotificationSettingResponse.ListResponse updateBulk(
        Long userId,
        NotificationSettingRequest.UpdateBulk request
    ) {
        List<UserNotificationSetting> updated = request.settings().stream()
            .map(item -> {
                UserNotificationSetting entity = upsert(
                    userId, item.category(), item.channel(), item.enabled()
                );
                publishChangedEvent(entity);
                return entity;
            })
            .toList();

        return NotificationSettingResponse.ListResponse.of(userId, updated);
    }

    /**
     * (userId, category, channel) row 가 있으면 enabled 만 갱신, 없으면 새로 생성.
     */
    private UserNotificationSetting upsert(
        Long userId,
        NotificationCategory category,
        NotificationChannel channel,
        boolean enabled
    ) {
        return settingRepository
            .findByUserIdAndCategoryAndChannel(userId, category, channel)
            .map(existing -> {
                existing.changeEnabled(enabled);
                return existing;
            })
            .orElseGet(() -> settingRepository.save(
                UserNotificationSetting.builder()
                    .userId(userId)
                    .category(category)
                    .channel(channel)
                    .enabled(enabled)
                    .build()
            ));
    }

    /**
     * Kafka 동기화용 도메인 이벤트 발행.
     */
    private void publishChangedEvent(UserNotificationSetting entity) {
        eventPublisher.publishEvent(NotificationSettingChangedEvent.from(entity));
    }
}
