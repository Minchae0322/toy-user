package com.example.toyauth.app.config;

import com.example.toyauth.app.common.enumuration.Provider;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;

/**
 * /oauth2/authorization/{registrationId} 인가 요청 진입 시:
 *  - Apple: response_mode=form_post 강제 (scope 에 name/email 있으면 Apple 이 요구).
 *  - 모든 provider: ?platform=ios|android 쿼리를 세션에 저장 → 콜백 핸들러가 deep link 분기에 사용.
 */
@Configuration
public class AppleOauth2RequestResolverConfig {

    public static final String PLATFORM_SESSION_KEY = "OAUTH2_PLATFORM";

    @Bean
    public OAuth2AuthorizationRequestResolver appleAwareAuthorizationRequestResolver(
        ClientRegistrationRepository clientRegistrationRepository) {

        DefaultOAuth2AuthorizationRequestResolver delegate =
            new DefaultOAuth2AuthorizationRequestResolver(
                clientRegistrationRepository, "/oauth2/authorization");

        return new OAuth2AuthorizationRequestResolver() {
            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
                capturePlatform(request);
                return customize(delegate.resolve(request));
            }

            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
                capturePlatform(request);
                return customize(delegate.resolve(request, registrationId));
            }

            private void capturePlatform(HttpServletRequest request) {
                String platform = request.getParameter("platform");
                if (platform != null && !platform.isBlank()) {
                    request.getSession(true).setAttribute(PLATFORM_SESSION_KEY, platform);
                }
            }

            private OAuth2AuthorizationRequest customize(OAuth2AuthorizationRequest req) {
                if (req == null) return null;
                String regId = (String) req.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
                if (!Provider.APPLE.getValue().equals(regId)) return req;

                Map<String, Object> additional = new HashMap<>(req.getAdditionalParameters());
                additional.put("response_mode", "form_post");
                return OAuth2AuthorizationRequest.from(req)
                    .additionalParameters(additional)
                    .build();
            }
        };
    }
}
