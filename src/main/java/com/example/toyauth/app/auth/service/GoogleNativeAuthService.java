package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.common.enumuration.OAuthAttributes;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.AuthErrorCode;
import com.example.toyauth.app.config.GoogleOauth2Properties;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;

/**
 * Google 네이티브 (Capacitor) 로그인 처리.
 *
 * Apple 과 동일하게 OIDC id_token 을 JWKS 로 검증한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleNativeAuthService {

    private static final String GOOGLE_ISSUER = "https://accounts.google.com";
    private static final String GOOGLE_JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";

    private final GoogleOauth2Properties properties;
    private final NativeLoginIssuer issuer;

    private JwtDecoder decoder;

    @PostConstruct
    void init() {
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withJwkSetUri(GOOGLE_JWK_SET_URI).build();
        nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(GOOGLE_ISSUER),
            audienceValidator(properties.getAudiences())
        ));
        this.decoder = nimbus;
    }

    public LoginResponseDto loginWithIdToken(String idToken, HttpServletResponse response) {
        log.info("[auth-login] Google 네이티브 로그인 진입");
        Jwt jwt = decode(idToken);
        log.info("[auth-login] Google id_token 검증 성공: sub={} aud={} exp={}",
            jwt.getSubject(), jwt.getAudience(), jwt.getExpiresAt());
        OAuth2UserProfile profile = OAuthAttributes.extract(Provider.GOOGLE.getValue(), jwt.getClaims());
        return issuer.issue(profile, response);
    }

    private Jwt decode(String idToken) {
        try {
            return decoder.decode(idToken);
        } catch (JwtException e) {
            log.warn("[auth-login] Google id_token 검증 실패 — allowedAudiences={} cause={}",
                properties.getAudiences(), e.getMessage());
            throw new RestApiException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }
    }

    private static OAuth2TokenValidator<Jwt> audienceValidator(List<String> allowed) {
        return jwt -> {
            if (allowed == null || allowed.isEmpty()) {
                return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "허용된 audience 가 설정되지 않았습니다.", null));
            }
            for (String aud : jwt.getAudience()) {
                if (allowed.contains(aud)) {
                    return OAuth2TokenValidatorResult.success();
                }
            }
            return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "허용되지 않은 audience: " + jwt.getAudience(), null));
        };
    }
}
