package com.example.toyauth.app.config;

import com.example.toyauth.app.auth.service.AppleClientSecretGenerator;
import com.example.toyauth.app.auth.service.AppleOidcUserService;
import com.example.toyauth.app.auth.service.OAuth2Service;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.filter.ExternalAuthenticationFilter;
import com.example.toyauth.app.common.filter.JwtFilter;
import com.example.toyauth.app.common.handler.LoginFailureHandler;
import com.example.toyauth.app.common.handler.LoginSuccessHandler;
import com.example.toyauth.app.common.handler.LogoutSuccessHandler;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.endpoint.DefaultAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequestEntityConverter;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import static com.example.toyauth.app.common.constants.GlobalConstants.*;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final OAuth2Service oAuth2Service;
    private final AppleOidcUserService appleOidcUserService;
    private final AppleClientSecretGenerator appleClientSecretGenerator;
    private final JwtFilter jwtFilter;

    private final ExternalAuthenticationFilter externalAuthenticationFilter;
    private final LoginSuccessHandler loginSuccessHandler;
    private final LogoutSuccessHandler logoutSuccessHandler;
    private final LoginFailureHandler loginFailureHandler;

    /**
     * 내부 API용 SecurityFilterChain (API Key 인증)
     */
    @Bean
    @Order(1)
    public SecurityFilterChain internalApiFilterChain(HttpSecurity http) throws Exception {
        return http
            .securityMatcher("/api/external/**")
            .addFilterBefore(externalAuthenticationFilter, BasicAuthenticationFilter.class)
            .cors(httpSecurityCorsConfigurer -> httpSecurityCorsConfigurer.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(authz -> authz
                .anyRequest().authenticated() // 모든 내부 API는 인증 필요
            )
            .build();
    }

    /**
     * 기존 JWT 인증용 SecurityFilterChain
     * @Order(2) - 내부 API가 아닌 모든 요청 처리
     */
    @Bean
    @Order(2)
    public SecurityFilterChain jwtFilterChain(HttpSecurity http) throws Exception {
        return http
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
            .cors(httpSecurityCorsConfigurer -> httpSecurityCorsConfigurer.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .formLogin(AbstractHttpConfigurer::disable)
            .oauth2Login(httpSecurityOAuth2LoginConfigurer -> httpSecurityOAuth2LoginConfigurer
                .successHandler(loginSuccessHandler)
                .failureHandler(loginFailureHandler)
                .authorizationEndpoint(authorizationEndpointConfig -> authorizationEndpointConfig
                    .authorizationRequestResolver(appleAwareAuthorizationRequestResolver(
                        http.getSharedObject(ClientRegistrationRepository.class))))
                .tokenEndpoint(tokenEndpointConfig -> tokenEndpointConfig
                    .accessTokenResponseClient(appleAwareTokenResponseClient()))
                .userInfoEndpoint(userInfoEndpointConfig -> userInfoEndpointConfig
                    .oidcUserService(appleOidcUserService)
                    .userService(oAuth2Service))
            )
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(logoutSuccessHandler)
                .deleteCookies("JSESSIONID")
                .invalidateHttpSession(true)                      // 세션 무효화
                .clearAuthentication(true)                        // 인증 정보 클리어
            )
            .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    /**
     * Apple 인가 요청에만 response_mode=form_post 추가.
     *
     * Why: Apple은 redirect 응답을 POST form 으로 돌려준다. (다른 provider 는 GET)
     */
    private OAuth2AuthorizationRequestResolver appleAwareAuthorizationRequestResolver(
        ClientRegistrationRepository repository) {
        DefaultOAuth2AuthorizationRequestResolver defaultResolver =
            new DefaultOAuth2AuthorizationRequestResolver(repository, "/oauth2/authorization");

        return new OAuth2AuthorizationRequestResolver() {
            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
                return customize(defaultResolver.resolve(request));
            }

            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
                return customize(defaultResolver.resolve(request, registrationId));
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

    /**
     * Apple 토큰 요청 시 client_secret 을 동적으로 생성한 ES256 JWT 로 치환.
     */
    private OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> appleAwareTokenResponseClient() {
        DefaultAuthorizationCodeTokenResponseClient client = new DefaultAuthorizationCodeTokenResponseClient();
        OAuth2AuthorizationCodeGrantRequestEntityConverter converter =
            new OAuth2AuthorizationCodeGrantRequestEntityConverter();
        converter.addParametersConverter(grantRequest -> {
            MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
            if (Provider.APPLE.getValue().equals(grantRequest.getClientRegistration().getRegistrationId())) {
                params.set(OAuth2ParameterNames.CLIENT_SECRET, appleClientSecretGenerator.generate());
            }
            return params;
        });
        client.setRequestEntityConverter(converter);
        return client;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.addAllowedOrigin(HTTP_HTTPS + "://localhost:5173");
        configuration.addAllowedOrigin(HTTP_HTTPS + "://" + SERVER_URL);
        configuration.addAllowedOrigin(HTTP_HTTPS +"://localhost:8081");
        configuration.addAllowedOrigin("https://yogurtte.com");
        configuration.addAllowedOrigin("http://54.180.89.70");
        configuration.addAllowedHeader("*");
        configuration.addAllowedMethod("*");
        configuration.addExposedHeader(ACCESS_TOKEN_HEADER_NAME);
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}