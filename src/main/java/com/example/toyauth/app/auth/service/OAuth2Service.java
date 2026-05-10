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
        log.info("OAuth2 사용자 정보 조회 시작: registrationId={}", registrationId);

        OAuth2User oAuth2User = getOAuth2User(userRequest);
        OAuth2UserProfile oAuth2UserProfile = OAuthAttributes.extract(registrationId,
                oAuth2User.getAttributes());

        log.info("OAuth2 프로필 추출: registrationId={} providerId={} email={}",
            registrationId, oAuth2UserProfile.getId(), oAuth2UserProfile.getEmail());

        User user = findUserOrElseCreate(oAuth2UserProfile);

        log.info("OAuth2 로그인 처리 완료: userId={} provider={}", user.getId(), registrationId);
        return MyUserDetails.fromOauth2User(user, oAuth2UserProfile.getAttributes());
    }

    private OAuth2User getOAuth2User(OAuth2UserRequest userRequest) {
        return new DefaultOAuth2UserService().loadUser(userRequest);
    }

    private User findUserOrElseCreate(OAuth2UserProfile oAuth2UserProfile) {
        return userRepository.findByProviderIdAndProviderAndActivated(oAuth2UserProfile.getId(),
                        Provider.ofProvider(oAuth2UserProfile.getProvider()), true)
                .orElseGet(() -> {
                    User saved = userRepository.save(oAuth2UserProfile.toEntity());
                    log.info("OAuth2 신규 사용자 생성: userId={} provider={} providerId={}",
                        saved.getId(), oAuth2UserProfile.getProvider(), oAuth2UserProfile.getId());
                    return saved;
                });
    }
}

