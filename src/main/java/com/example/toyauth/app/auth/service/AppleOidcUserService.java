  package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.common.enumuration.OAuthAttributes;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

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
            return delegate.loadUser(userRequest);
        }

        OAuth2UserProfile profile = OAuthAttributes.extract(
            registrationId,
            userRequest.getIdToken().getClaims()
        );

        User user = userRepository.findByProviderIdAndProviderAndActivated(
                profile.getId(), Provider.ofProvider(profile.getProvider()), true)
            .orElseGet(() -> userRepository.save(profile.toEntity()));

        return MyUserDetails.fromOidcUser(user, userRequest.getIdToken());
    }
}
