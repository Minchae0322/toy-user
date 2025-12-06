package com.example.toyauth.app.user.controller;


import com.example.toyauth.app.common.annotation.CheckUserOwn;
import com.example.toyauth.app.common.annotation.CheckUserOwnOrAdmin;
import com.example.toyauth.app.common.annotation.CurrentUserId;
import com.example.toyauth.app.user.controller.dto.UserCreateDto;
import com.example.toyauth.app.user.controller.dto.UserRequest;
import com.example.toyauth.app.user.controller.dto.UserResponse;
import com.example.toyauth.app.user.controller.dto.UserSignRequest;
import com.example.toyauth.app.user.controller.dto.UserSignResponse.SignupResponse;
import com.example.toyauth.app.user.controller.dto.UserUpdateDto;
import com.example.toyauth.app.user.service.EmailVerificationService;
import com.example.toyauth.app.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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

        log.debug("사용자 프로필 업데이트 요청 - userId: {}, request: {}", userId, userUpdateDto);

        UserResponse.Get response = userService.updateUser(userId, userUpdateDto);

        log.debug("사용자 프로필 업데이트 완료 - userId: {}", userId);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/auth/email/send-code")
    @Operation(summary = "이메일 인증 코드 발송")
    public ResponseEntity<Void> sendVerificationCode(
        @Valid @RequestBody UserSignRequest.EmailVerificationRequest request
    ) {
        log.debug("인증 코드 발송 - email: {}", request.email());
        emailVerificationService.sendVerificationCode(request.email());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/auth/email/verify-code")
    @Operation(summary = "이메일 인증 코드 확인")
    public ResponseEntity<String> verifyEmailCode(
        @Valid @RequestBody UserSignRequest.VerifyCodeRequest request
    ) {
        log.debug("인증 코드 확인 - email: {}", request.email());
        String token = emailVerificationService.verifyCode(request);
        return ResponseEntity.ok(token);
    }

    @PostMapping("/auth/signup")
    @Operation(summary = "회원가입")
    public ResponseEntity<SignupResponse> signup(
        @Valid @RequestBody UserSignRequest.SignupRequest request
    ) {
        log.debug("회원가입 - email: {}", request.email());
        SignupResponse response = userService.signup(request);
        return ResponseEntity.ok(response);
    }


    @PostMapping("/{userId}/follow")
    @Operation(summary = "팔로우 토글 (팔로우/언팔로우)", tags = "UserController")
    public ResponseEntity<UserResponse.FollowToggle> toggleFollow(
        @PathVariable Long userId,
        @CurrentUserId Long currentUserId) {

        return ResponseEntity.ok(userService.toggleFollow(currentUserId, userId));
    }

}
