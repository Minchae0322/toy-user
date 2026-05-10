package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.config.AppleOauth2Properties;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.RequiredArgsConstructor;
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
@Component
@RequiredArgsConstructor
public class AppleClientSecretGenerator {

    private static final String APPLE_AUDIENCE = "https://appleid.apple.com";
    private static final long EXPIRATION_SECONDS = 60L * 60L * 24L * 30L * 5L; // ~5 months (Apple max 6)

    private final AppleOauth2Properties properties;

    public String generate() {
        Instant now = Instant.now();

        return Jwts.builder()
            .setHeaderParams(Map.of(
                JwsHeader.KEY_ID, properties.getKeyId(),
                JwsHeader.ALGORITHM, SignatureAlgorithm.ES256.getValue()
            ))
            .setIssuer(properties.getTeamId())
            .setIssuedAt(Date.from(now))
            .setExpiration(Date.from(now.plus(EXPIRATION_SECONDS, ChronoUnit.SECONDS)))
            .setAudience(APPLE_AUDIENCE)
            .setSubject(properties.getClientId())
            .signWith(loadPrivateKey(), SignatureAlgorithm.ES256)
            .compact();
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
            throw new IllegalStateException("Apple private key 로드 실패", e);
        }
    }
}
