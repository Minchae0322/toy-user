  package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.common.enumuration.OAuthAttributes;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

@Slf4j
@Transactional
@Service
@RequiredArgsConstructor
public class AppleOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final UserRepository userRepository;
    private final OidcUserService delegate = new OidcUserService();

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        if (!Provider.APPLE.getValue().equals(registrationId)) {
            log.debug("[auth-login] OIDC 비-Apple 흐름 위임: registrationId={}", registrationId);
            return delegate.loadUser(userRequest);
        }

        log.info("[auth-login] Apple OIDC 사용자 정보 추출 시작: sub={} aud={} exp={}",
            userRequest.getIdToken().getSubject(),
            userRequest.getIdToken().getAudience(),
            userRequest.getIdToken().getExpiresAt());

        OAuth2UserProfile profile = OAuthAttributes.extract(
            registrationId,
            userRequest.getIdToken().getClaims()
        );

        Provider provider = Provider.ofProvider(profile.getProvider());

        // activated 무관 조회 — 탈퇴 사용자 재로그인 차단을 위함
        User user = userRepository.findByProviderIdAndProvider(profile.getId(), provider)
            .map(found -> {
                if (!found.isActivated()) {
                    // 탈퇴(비활성) 사용자의 Apple OIDC 재로그인 차단
                    log.warn("[auth-login] 탈퇴한 Apple OIDC 사용자 로그인 시도: userId={} providerId={}",
                        found.getId(), profile.getId());
                    throw new OAuth2AuthenticationException("withdrawn_user");
                }
                return found;
            })
            .orElseGet(() -> {
                User saved = userRepository.save(profile.toEntity());
                log.info("[auth-login] Apple 신규 사용자 생성: userId={} providerId={}", saved.getId(), profile.getId());
                return saved;
            });

        log.info("[auth-login] Apple OIDC 로그인 처리 완료: userId={}", user.getId());
        return MyUserDetails.fromOidcUser(user, userRequest.getIdToken());
    }
}
