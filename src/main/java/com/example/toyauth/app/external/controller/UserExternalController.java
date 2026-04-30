package com.example.toyauth.app.external.controller;


import com.example.toyauth.app.external.controller.dto.UserExternalDto;
import com.example.toyauth.app.external.controller.dto.UserFcmTokensExternalDto;
import com.example.toyauth.app.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

  @GetMapping("/{userId}")
  @Operation(summary = "단일 활성 사용자 조회")
  public ResponseEntity<UserExternalDto> getActivateUserInfo(@PathVariable Long userId) {
    log.info("외부 사용자 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getUserForExternal(userId));
  }

  @GetMapping("")
  @Operation(summary = "활성 사용자 목록 조회")
  public ResponseEntity<List<UserExternalDto>> getUserInfos(@RequestParam List<Long> userIds) {
    log.info("외부 사용자 목록 조회 - userIds: {}", userIds);
    return ResponseEntity.ok(userService.getUsersForExternal(userIds));
  }

  @GetMapping("/{userId}/followings")
  @Operation(summary = "사용자 팔로잉 아이디 목록 조회")
  public ResponseEntity<List<Long>> getUserFollowings(@PathVariable Long userId) {
    log.info("팔로잉 목록 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getUserFollowingIds(userId));
  }

  @GetMapping("/{userId}/fcm-tokens")
  @Operation(
      summary = "단일 사용자의 FCM 토큰 목록 조회",
      description = "발송 측에서 토큰만 즉시 필요하거나 카프카 카피본 폴백 용도로 사용"
  )
  public ResponseEntity<List<String>> getUserFcmTokens(@PathVariable Long userId) {
    log.info("외부 FCM 토큰 조회 - userId: {}", userId);
    return ResponseEntity.ok(userService.getFcmTokensForExternal(userId));
  }

  @GetMapping("/fcm-tokens")
  @Operation(
      summary = "다건 사용자의 FCM 토큰 목록 조회",
      description = "userIds 별 토큰 묶음 반환. 토큰이 하나도 없는 사용자는 응답에서 제외"
  )
  public ResponseEntity<List<UserFcmTokensExternalDto>> getUsersFcmTokens(
      @RequestParam List<Long> userIds) {
    log.info("외부 FCM 토큰 다건 조회 - userIds: {}", userIds);
    return ResponseEntity.ok(userService.getFcmTokensForExternal(userIds));
  }

}
