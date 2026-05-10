package com.example.toyauth.app.config;

import com.example.toyauth.app.common.enumuration.Provider;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;

/**
 * Apple 인가 요청에 response_mode=form_post 를 강제로 추가한다.
 *
 * Why: Apple 공식 문서상 scope 에 name 또는 email 이 포함되면 response_mode 를 반드시 form_post 로
 * 명시해야 한다. 누락 시 Apple 이 콜백에 code/state 를 정상적으로 전달하지 않아 invalid_request 발생.
 *
 * 별도 @Configuration 으로 분리한 이유는, SecurityConfig 안에서 http.getSharedObject(...) 로
 * ClientRegistrationRepository 를 가져오면 부팅 단계에 null 인 문제 때문이다. @Bean 메서드 인자로 받으면
 * Spring DI 가 보장한다.
 */
@Slf4j
@Configuration
public class AppleOauth2RequestResolverConfig {

    @Bean
    public OAuth2AuthorizationRequestResolver appleAwareAuthorizationRequestResolver(
        ClientRegistrationRepository clientRegistrationRepository) {

        DefaultOAuth2AuthorizationRequestResolver delegate =
            new DefaultOAuth2AuthorizationRequestResolver(
                clientRegistrationRepository, "/oauth2/authorization");

        return new OAuth2AuthorizationRequestResolver() {
            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
                return customize(delegate.resolve(request));
            }

            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
                return customize(delegate.resolve(request, registrationId));
            }

            private OAuth2AuthorizationRequest customize(OAuth2AuthorizationRequest req) {
                if (req == null) {
                    log.warn("OAuth2 authorization request resolved to null (registrationId 매칭 실패 또는 잘못된 진입)");
                    return null;
                }
                String regId = (String) req.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
                log.info("OAuth2 인가요청 생성: provider={} state={} redirectUri={} authorizationUri={} additionalParams={}",
                    regId, req.getState(), req.getRedirectUri(), req.getAuthorizationUri(), req.getAdditionalParameters());

                if (!Provider.APPLE.getValue().equals(regId)) return req;

                Map<String, Object> additional = new HashMap<>(req.getAdditionalParameters());
                additional.put("response_mode", "form_post");
                OAuth2AuthorizationRequest customized = OAuth2AuthorizationRequest.from(req)
                    .additionalParameters(additional)
                    .build();
                log.info("Apple 인가요청 커스터마이징 완료: state={} authorizationRequestUri={}",
                    customized.getState(), customized.getAuthorizationRequestUri());
                return customized;
            }
        };
    }
}
