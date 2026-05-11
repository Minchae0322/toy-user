package com.example.toyauth.app.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.file.repository.AttachmentFileRepository;
import com.example.toyauth.app.follow.repository.FollowRepository;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.fcm.repository.FcmTokenRepository;
import com.example.toyauth.app.user.repository.UserAttachmentFileRepository;
import com.example.toyauth.app.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserService 단위 테스트")
class UserServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private FollowRepository followRepository;
    @Mock private EmailVerificationService emailVerificationService;
    @Mock private AttachmentFileRepository attachmentFileRepository;
    @Mock private UserAttachmentFileRepository userAttachmentFileRepository;
    @Mock private FcmTokenRepository fcmTokenRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private ApplicationEventPublisher eventPublisher;

    @InjectMocks private UserService userService;

    /**
     * 회원 탈퇴 — 소프트 딜리트 + refresh token 무효화 흐름 검증.
     */
    @Nested
    @DisplayName("withdrawUser")
    class WithdrawUser {

        @Test
        @DisplayName("정상 탈퇴 시 activated=false 로 전환되고 refresh token 이 삭제된다")
        void withdrawSuccess() {
            // given — 활성 사용자
            Long userId = 1L;
            User user = activeUser(userId);
            given(userRepository.findByIdAndActivated(userId, true))
                .willReturn(Optional.of(user));

            // when — 탈퇴 호출
            userService.withdrawUser(userId);

            // then — 도메인 상태 비활성화
            assertThat(user.isActivated()).isFalse();
            // and — refresh token 강제 삭제
            verify(refreshTokenRepository).deleteByUserId(userId);
        }

        @Test
        @DisplayName("이미 탈퇴한(=비활성) 사용자에 대해 USER_NOT_FOUND 가 발생하고 refresh 삭제는 호출되지 않는다")
        void withdrawAlreadyWithdrawn() {
            // given — 비활성 사용자라 findByIdAndActivated(..., true) 가 빈 결과
            Long userId = 1L;
            given(userRepository.findByIdAndActivated(userId, true))
                .willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> userService.withdrawUser(userId))
                .isInstanceOf(RestApiException.class)
                .extracting("errorCode").isEqualTo(UserErrorCode.USER_NOT_FOUND);

            // 트랜잭션이 throw 로 종료됐으므로 refresh 삭제는 호출되어선 안 됨
            verify(refreshTokenRepository, never()).deleteByUserId(any());
        }
    }

    /**
     * 테스트용 활성 사용자 빌더 — User 엔티티의 @Builder 가 activated 기본값을 무시하므로
     * 테스트에서는 명시적으로 activated(true) 를 지정해야 한다.
     */
    private User activeUser(Long id) {
        return User.builder()
            .id(id)
            .username("user" + id + "@test.com")
            .email("user" + id + "@test.com")
            .password("encoded")
            .nickname("nick" + id)
            .role(Role.USER)
            .provider(Provider.COMMON)
            .activated(true)
            .build();
    }
}
