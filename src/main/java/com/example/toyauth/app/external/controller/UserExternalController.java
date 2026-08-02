package com.example.toyauth.app.external.controller;


import com.example.toyauth.app.external.controller.dto.NotificationSettingsBatchRequest;
import com.example.toyauth.app.external.controller.dto.NotificationSettingsExternalDto;
import com.example.toyauth.app.external.controller.dto.UserExternalDto;
import com.example.toyauth.app.external.controller.dto.UserFcmTokensExternalDto;
import com.example.toyauth.app.notification.service.UserNotificationSettingService;
import com.example.toyauth.app.user.service.UserService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "UserExternalController", description = "사용자 API")
@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping(value = "/external/users")
public class UserExternalController {

  private final UserService userService;
  private final UserNotificationSettingService notificationSettingService;

  @GetMapping("/{userId}")
  @Operation(summary = "단일 활성 사용자 조회")
  public ResponseEntity<UserExternalDto> getActivateUserInfo(@PathVariable Long userId) {
    log.info("[external-api] 외부 사용자 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getUserForExternal(userId));
  }

  @GetMapping("")
  @Operation(summary = "활성 사용자 목록 조회")
  public ResponseEntity<List<UserExternalDto>> getUserInfos(@RequestParam List<Long> userIds) {
    log.info("[external-api] 외부 사용자 목록 조회 - userIds: {}", userIds);
    return ResponseEntity.ok(userService.getUsersForExternal(userIds));
  }

  @GetMapping("/{userId}/followings")
  @Operation(summary = "사용자 팔로잉 아이디 목록 조회")
  public ResponseEntity<List<Long>> getUserFollowings(@PathVariable Long userId) {
    log.info("[external-api] 팔로잉 목록 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getUserFollowingIds(userId));
  }

  @GetMapping("/{userId}/fcm-tokens")
  @Operation(
      summary = "단일 사용자의 FCM 토큰 목록 조회",
      description = "발송 측에서 토큰만 즉시 필요하거나 카프카 카피본 폴백 용도로 사용"
  )
  public ResponseEntity<List<String>> getUserFcmTokens(@PathVariable Long userId) {
    log.info("[external-api] 외부 FCM 토큰 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getFcmTokensForExternal(userId));
  }

  @GetMapping("/fcm-tokens")
  @Operation(
      summary = "다건 사용자의 FCM 토큰 목록 조회",
      description = "userIds 별 토큰 묶음 반환. 토큰이 하나도 없는 사용자는 응답에서 제외"
  )
  public ResponseEntity<List<UserFcmTokensExternalDto>> getUsersFcmTokens(
      @RequestParam List<Long> userIds) {
    log.info("[external-api] 외부 FCM 토큰 다건 조회 - userIds: {}", userIds);
    return ResponseEntity.ok(userService.getFcmTokensForExternal(userIds));
  }

  @GetMapping("/{userId}/notification-settings")
  @Operation(
      summary = "단일 사용자의 알림 설정 조회",
      description = "chat-service 카피본 TTL 만료 / 미스 시 폴백 조회용. "
          + "응답에 없는 (category, channel) 조합은 default ON"
  )
  public ResponseEntity<NotificationSettingsExternalDto> getUserNotificationSettings(
      @PathVariable Long userId) {
    log.info("[external-api] 외부 알림 설정 조회 - userId: {}", userId);
    return ResponseEntity.ok(notificationSettingService.getSettingsForExternal(userId));
  }

  @PostMapping("/notification-settings/batch")
  @Operation(
      summary = "다건 사용자의 알림 설정 조회",
      description = "userIds 별 OFF row 묶음 반환. OFF 가 없는 사용자도 settings:[] 로 포함 — "
          + "호출자가 '응답 누락' 과 '모두 ON' 을 구분해야 캐시 채우기에서 stale ON 이 안 남음. "
          + "URL 길이/IN 절 한계 회피 위해 GET 이 아닌 POST + body. max 1000건"
  )
  public ResponseEntity<List<NotificationSettingsExternalDto>> getUsersNotificationSettings(
      @Valid @RequestBody NotificationSettingsBatchRequest request) {
    log.info("[external-api] 외부 알림 설정 다건 조회 - userIds count: {}", request.userIds().size());
    return ResponseEntity.ok(notificationSettingService.getSettingsForExternal(request.userIds()));
  }

}
