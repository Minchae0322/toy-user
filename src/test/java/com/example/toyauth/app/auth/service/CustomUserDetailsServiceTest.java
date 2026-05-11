package com.example.toyauth.app.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * CustomUserDetailsService — form 로그인 흐름의 사용자 로딩 단계 검증.
 *
 * <p>핵심: 회원탈퇴(=activated=false) 사용자가 폼 로그인 시도 시
 * {@link UserErrorCode#ACCOUNT_DELETED} (HTTP 410) 로 차단되어야 한다.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CustomUserDetailsService 단위 테스트")
class CustomUserDetailsServiceTest {

    @Mock private UserRepository userRepository;

    @InjectMocks private CustomUserDetailsService customUserDetailsService;

    @Test
    @DisplayName("활성 사용자는 정상적으로 UserDetails 가 반환된다")
    void loadActivatedUser() {
        // given — 활성 사용자
        String username = "active@test.com";
        User user = userOf(1L, username, true);
        given(userRepository.findByUsernameAndProvider(username, Provider.COMMON))
            .willReturn(Optional.of(user));

        // when
        UserDetails details = customUserDetailsService.loadUserByUsername(username);

        // then
        assertThat(details).isNotNull();
        assertThat(details.getUsername()).isEqualTo(username);
    }

    @Test
    @DisplayName("탈퇴(비활성) 사용자는 ACCOUNT_DELETED 예외로 로그인이 차단된다")
    void rejectWithdrawnUser() {
        // given — 탈퇴 처리된 사용자 (activated=false)
        String username = "withdrawn@test.com";
        User user = userOf(1L, username, false);
        given(userRepository.findByUsernameAndProvider(username, Provider.COMMON))
            .willReturn(Optional.of(user));

        // when & then
        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername(username))
            .isInstanceOf(RestApiException.class)
            .extracting("errorCode").isEqualTo(UserErrorCode.ACCOUNT_DELETED);
    }

    @Test
    @DisplayName("존재하지 않는 사용자는 USER_NOT_FOUND 예외")
    void rejectMissingUser() {
        // given — 미존재 사용자
        String username = "missing@test.com";
        given(userRepository.findByUsernameAndProvider(username, Provider.COMMON))
            .willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername(username))
            .isInstanceOf(RestApiException.class)
            .extracting("errorCode").isEqualTo(UserErrorCode.USER_NOT_FOUND);
    }

    /**
     * 테스트용 사용자 빌더 — activated 기본값이 @Builder 에서 무시되므로 명시 지정 필요.
     */
    private User userOf(Long id, String username, boolean activated) {
        return User.builder()
            .id(id)
            .username(username)
            .email(username)
            .password("encoded")
            .nickname("nick" + id)
            .role(Role.USER)
            .provider(Provider.COMMON)
            .activated(activated)
            .build();
    }
}
