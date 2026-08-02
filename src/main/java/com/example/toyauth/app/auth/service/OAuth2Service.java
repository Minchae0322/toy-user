package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.common.enumuration.OAuthAttributes;
import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Slf4j
@Transactional
@Service
@RequiredArgsConstructor
public class OAuth2Service implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final UserRepository userRepository;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        log.info("[auth-login] OAuth2 사용자 정보 조회 시작: registrationId={}", registrationId);

        OAuth2User oAuth2User = getOAuth2User(userRequest);
        OAuth2UserProfile oAuth2UserProfile = OAuthAttributes.extract(registrationId,
                oAuth2User.getAttributes());

        log.info("[auth-login] OAuth2 프로필 추출: registrationId={} providerId={} email={}",
            registrationId, oAuth2UserProfile.getId(), oAuth2UserProfile.getEmail());

        User user = findUserOrElseCreate(oAuth2UserProfile);

        log.info("[auth-login] OAuth2 로그인 처리 완료: userId={} provider={}", user.getId(), registrationId);
        return MyUserDetails.fromOauth2User(user, oAuth2UserProfile.getAttributes());
    }

    private OAuth2User getOAuth2User(OAuth2UserRequest userRequest) {
        return new DefaultOAuth2UserService().loadUser(userRequest);
    }

    /**
     * (providerId, provider) 기준으로 사용자 조회 — 없으면 신규 생성한다.
     *
     * <p>탈퇴(비활성) 사용자가 동일 OAuth 계정으로 재로그인 시도하는 경우
     * 신규 가입으로 우회되지 않도록 차단하기 위해 activated 무관하게 먼저 조회하고,
     * 비활성 상태면 {@link OAuth2AuthenticationException} 을 던진다.</p>
     */
    private User findUserOrElseCreate(OAuth2UserProfile oAuth2UserProfile) {
        Provider provider = Provider.ofProvider(oAuth2UserProfile.getProvider());

        // activated 무관 조회 — 탈퇴 사용자 재로그인 차단을 위함
        return userRepository.findByProviderIdAndProvider(oAuth2UserProfile.getId(), provider)
                .map(user -> {
                    if (!user.isActivated()) {
                        // 탈퇴(비활성) 사용자의 OAuth 재로그인 차단
                        log.warn("[auth-login] 탈퇴한 OAuth2 사용자 로그인 시도: userId={} provider={} providerId={}",
                            user.getId(), provider, oAuth2UserProfile.getId());
                        throw new OAuth2AuthenticationException("withdrawn_user");
                    }
                    return user;
                })
                .orElseGet(() -> {
                    User saved = userRepository.save(oAuth2UserProfile.toEntity());
                    log.info("[auth-login] OAuth2 신규 사용자 생성: userId={} provider={} providerId={}",
                        saved.getId(), oAuth2UserProfile.getProvider(), oAuth2UserProfile.getId());
                    return saved;
                });
    }
}

