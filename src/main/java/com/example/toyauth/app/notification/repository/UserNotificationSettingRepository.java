package com.example.toyauth.app.notification.repository;

import com.example.toyauth.app.notification.domain.NotificationCategory;
import com.example.toyauth.app.notification.domain.NotificationChannel;
import com.example.toyauth.app.notification.domain.UserNotificationSetting;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserNotificationSettingRepository extends
    JpaRepository<UserNotificationSetting, Long> {

    /**
     * 단건 조회 — 토글 시 기존 row 가 있는지 확인용.
     */
    Optional<UserNotificationSetting> findByUserIdAndCategoryAndChannel(
        Long userId,
        NotificationCategory category,
        NotificationChannel channel
    );

    /**
     * 사용자 전체 설정 조회 — GET /notification-settings 응답 구성에 사용.
     */
    List<UserNotificationSetting> findAllByUserId(Long userId);
}
