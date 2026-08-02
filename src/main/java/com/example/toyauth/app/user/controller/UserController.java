package com.example.toyauth.app.user.controller;


import com.example.toyauth.app.common.annotation.CheckUserOwn;
import com.example.toyauth.app.common.annotation.CheckUserOwnOrAdmin;
import com.example.toyauth.app.common.annotation.CurrentUserId;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowerSearch;
import com.example.toyauth.app.user.controller.dto.FollowCondition.FollowingSearch;
import com.example.toyauth.app.user.controller.dto.PasswordResetRequest;
import com.example.toyauth.app.user.controller.dto.UserCreateDto;
import com.example.toyauth.app.user.controller.dto.UserFollowResponse;
import com.example.toyauth.app.user.controller.dto.UserRequest;
import com.example.toyauth.app.user.controller.dto.UserResponse;
import com.example.toyauth.app.user.controller.dto.UserSignRequest;
import com.example.toyauth.app.user.controller.dto.UserSignResponse.SignupResponse;
import com.example.toyauth.app.user.service.EmailVerificationService;
import com.example.toyauth.app.user.service.PasswordResetService;
import com.example.toyauth.app.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
    import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "UserController", description = "사용자 로그인")
@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping(value = "/user")
public class UserController {

    private final UserService userService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordResetService passwordResetService;

    @PostMapping("")
    @Operation(summary = "사용자 생성",
            tags = "UserController")
    public ResponseEntity<Long> createUser(@RequestBody @Valid UserCreateDto userCreateDto) {
        return ResponseEntity.ok(userService.createUser(userCreateDto));
    }

    @GetMapping("/{userId}")
    @Operation(summary = "단일 사용자 조회",
            tags = "UserController")
    @CheckUserOwnOrAdmin
    public ResponseEntity<UserResponse.Get> getUser(@PathVariable Long userId) {
        return ResponseEntity.ok(userService.getUser(userId));
    }

    @GetMapping("/{userId}/profile")
    @Operation(summary = "사용자 프로필 조회", tags = "UserController")
    public ResponseEntity<UserResponse.UserProfile> getUser(@PathVariable Long userId,
        @CurrentUserId(required = false) Long currentUserId) {

        return ResponseEntity.ok(userService.getUserProfile(userId, currentUserId));
    }

    @PutMapping(value = "/{userId}/password")
    @Operation(summary = "비밀번호 변경", tags = "UserController")
    @CheckUserOwn
    public ResponseEntity<Long> changePassword(
            @PathVariable Long userId,
            @Valid @RequestBody UserRequest.UserPasswordChangeDto userPasswordChangeDto) {

        return ResponseEntity.ok(userService.changePassword(userId, userPasswordChangeDto));
    }

    @PutMapping(value = "/{userId}")
    @Operation(summary = "사용자 프로필 정보 변경", tags = "UserController")
    @CheckUserOwnOrAdmin
    public ResponseEntity<UserResponse.Get> updateUser(
            @PathVariable Long userId,
            @RequestBody @Valid UserRequest.UserProfileUpdate userUpdateDto) {

        log.info("[user] 사용자 프로필 업데이트 요청 - userId: {}, request: {}", userId, userUpdateDto);

        UserResponse.Get response = userService.updateUser(userId, userUpdateDto);

        log.info("[user] 사용자 프로필 업데이트 완료 - userId: {}", userId);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/privacy-policy/consent")
    @Operation(
        summary = "개인정보 처리방침 동의",
        description = "현재 시행 버전(app.privacy-policy.current-version)에 대한 동의 기록을 저장한다. 클라이언트는 응답의 consentRequired=true 일 때 호출.",
        tags = "UserController"
    )
    public ResponseEntity<Void> agreeToPrivacyPolicy(@CurrentUserId Long currentUserId) {
        log.info("[user] 개인정보 처리방침 동의 - userId: {}", currentUserId);
        userService.agreeToPrivacyPolicy(currentUserId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping(value = "/{userId}")
    @Operation(
        summary = "회원 탈퇴",
        description = "계정을 비활성화(소프트 딜리트)한다. 탈퇴 후에는 form/OAuth 로그인 모두 차단된다.",
        tags = "UserController"
    )
    @CheckUserOwn
    public ResponseEntity<Void> withdrawUser(@PathVariable Long userId) {
        log.info("[user] 회원 탈퇴 요청 - userId: {}", userId);

        userService.withdrawUser(userId);

        log.info("[user] 회원 탈퇴 완료 - userId: {}", userId);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{userId}/following")
    @Operation(summary = "팔로잉 목록 조회", description = "특정 유저가 팔로우하는 유저 목록 조회")
    public ResponseEntity<UserFollowResponse.FollowingListResponse> getFollowingList(
        @PathVariable Long userId,
        @CurrentUserId Long currentUserId,
        @ParameterObject @ModelAttribute FollowingSearch condition) {

        return ResponseEntity.ok(userService.getFollowingList(userId, currentUserId, condition));
    }

    @GetMapping("/{userId}/followers")
    @Operation(summary = "팔로워 목록 조회", description = "특정 유저를 팔로우하는 유저 목록 조회")
    public ResponseEntity<UserFollowResponse.FollowerListResponse> getFollowerList(
        @PathVariable Long userId,
        @CurrentUserId Long currentUserId,
        @ParameterObject @ModelAttribute FollowerSearch condition) {

        return ResponseEntity.ok(userService.getFollowerList(userId, currentUserId, condition));
    }


    @PostMapping("/{userId}/follow")
    @Operation(summary = "팔로우 토글 (팔로우/언팔로우)", tags = "UserController")
    public ResponseEntity<UserResponse.FollowToggle> toggleFollow(
        @PathVariable Long userId,
        @CurrentUserId Long currentUserId) {

        return ResponseEntity.ok(userService.toggleFollow(currentUserId, userId));
    }


    @PostMapping("/auth/email/send-code")
    @Operation(summary = "이메일 인증 코드 발송")
    public ResponseEntity<Void> sendVerificationCode(
        @Valid @RequestBody UserSignRequest.EmailVerificationRequest request
    ) {
        log.info("[user] 인증 코드 발송 - email: {}", request.email());
        emailVerificationService.sendVerificationCode(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/auth/email/verify-code")
    @Operation(summary = "이메일 인증 코드 확인")
    public ResponseEntity<String> verifyEmailCode(
        @Valid @RequestBody UserSignRequest.VerifyCodeRequest request
    ) {
        log.info("[user] 인증 코드 확인 - email: {}", request.email());
        String token = emailVerificationService.verifyCode(request);
        return ResponseEntity.ok(token);
    }

    @PostMapping("/auth/signup")
    @Operation(summary = "회원가입")
    public ResponseEntity<SignupResponse> signup(
        @Valid @RequestBody UserSignRequest.SignupRequest request
    ) {
        log.info("[user] 회원가입 - email: {}", request.email());
        SignupResponse response = userService.signup(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/auth/password/send-code")
    @Operation(
        summary = "비밀번호 재설정 인증 코드 발송",
        description = "이메일 enumeration 방지를 위해 가입/미가입 여부와 무관하게 200 OK 반환"
    )
    public ResponseEntity<Void> sendPasswordResetCode(
        @Valid @RequestBody PasswordResetRequest.SendCodeRequest request
    ) {
        log.info("[user] 비번 재설정 코드 발송 요청 - email: {}", request.email());
        passwordResetService.sendResetCode(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/auth/password/verify-code")
    @Operation(summary = "비밀번호 재설정 인증 코드 확인", description = "성공 시 일회용 reset 토큰 반환")
    public ResponseEntity<String> verifyPasswordResetCode(
        @Valid @RequestBody PasswordResetRequest.VerifyCodeRequest request
    ) {
        log.info("[user] 비번 재설정 코드 확인 - email: {}", request.email());
        String token = passwordResetService.verifyResetCode(request.email(), request.code());
        return ResponseEntity.ok(token);
    }

    @PostMapping("/auth/password/reset")
    @Operation(summary = "비밀번호 재설정", description = "verify-code에서 받은 토큰으로 새 비밀번호 적용")
    public ResponseEntity<Void> resetPassword(
        @Valid @RequestBody PasswordResetRequest.ResetRequest request
    ) {
        log.info("[user] 비번 재설정 확정 - email: {}", request.email());
        passwordResetService.resetPassword(request.email(), request.token(), request.newPassword());
        return ResponseEntity.ok().build();
    }

}
