package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.config.AppleOauth2Properties;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/**
 * Apple OAuth2 client_secret JWT 생성기.
 *
 * Why: Apple은 정적 client_secret 대신 매 요청마다 ES256 서명 JWT 를 요구한다.
 * (Service ID = sub/iss = team-id, header.kid = key-id, audience = appleid.apple.com)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppleClientSecretGenerator {

    private static final String APPLE_AUDIENCE = "https://appleid.apple.com";
    private static final long EXPIRATION_SECONDS = 60L * 60L * 24L * 30L * 5L; // ~5 months (Apple max 6)

    private final AppleOauth2Properties properties;

    public String generate() {
        validateProperties();
        Instant now = Instant.now();
        Instant exp = now.plus(EXPIRATION_SECONDS, ChronoUnit.SECONDS);

        log.info("[auth-login] Apple client_secret JWT 생성: kid={} iss={} sub={} aud={} exp={}",
            properties.getKeyId(), properties.getTeamId(), properties.getClientId(), APPLE_AUDIENCE, exp);

        return Jwts.builder()
            .setHeaderParams(Map.of(
                JwsHeader.KEY_ID, properties.getKeyId(),
                JwsHeader.ALGORITHM, SignatureAlgorithm.ES256.getValue()
            ))
            .setIssuer(properties.getTeamId())
            .setIssuedAt(Date.from(now))
            .setExpiration(Date.from(exp))
            .setAudience(APPLE_AUDIENCE)
            .setSubject(properties.getClientId())
            .signWith(loadPrivateKey(), SignatureAlgorithm.ES256)
            .compact();
    }

    private void validateProperties() {
        if (isBlank(properties.getTeamId()) || isBlank(properties.getKeyId())
            || isBlank(properties.getClientId()) || isBlank(properties.getPrivateKey())) {
            log.error("[auth-login] Apple OAuth 자격증명 누락: teamId={} keyId={} clientId={} privateKeyPresent={}",
                properties.getTeamId(), properties.getKeyId(), properties.getClientId(),
                !isBlank(properties.getPrivateKey()));
            throw new IllegalStateException("Apple OAuth 자격증명이 설정되지 않았습니다 (app.oauth2.apple.*)");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private PrivateKey loadPrivateKey() {
        try {
            String pem = properties.getPrivateKey()
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(pem);
            return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception e) {
            log.error("[auth-login] Apple private key 로드 실패: {}", e.getMessage());
            throw new IllegalStateException("Apple private key 로드 실패", e);
        }
    }
}
