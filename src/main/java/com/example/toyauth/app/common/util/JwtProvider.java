package com.example.toyauth.app.common.util;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.common.dto.JwtDto;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
// 명시 import — io.jsonwebtoken.* 와일드카드로는 security 하위 패키지가 안 들어온다
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.Key;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
@Slf4j
public class JwtProvider {

    public static final Long ACCESS_TOKEN_EXPIRATION = 60 * 60 * 1000L;
    public static final Long REFRESH_TOKEN_EXPIRATION = 30 * 24 * 60 * 60 * 1000L;

    private final Key key;

    public JwtProvider(@Value("${jwt.secret}") String secretKey) {
        byte[] keyBytes = Base64.getDecoder().decode(secretKey);
        this.key = Keys.hmacShaKeyFor(keyBytes);
    }

    public JwtDto generateAccessAndRefreshTokens(Authentication authentication) {
        String accessToken = generateToken(authentication, ACCESS_TOKEN_EXPIRATION);
        String refreshToken = generateToken(authentication, REFRESH_TOKEN_EXPIRATION);

        return JwtDto.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();
    }

    public String generateToken(Authentication authentication, Long expirationFromCreated) {
        Claims claims = generateTokenClaims((MyUserDetails) authentication.getPrincipal());

        return Jwts.builder()
                .setClaims(claims)
                .setExpiration(getTokenExpiresIn(expirationFromCreated))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public String generateToken(MyUserDetails userDetails, Long expirationFromCreated) {
        Claims claims = generateTokenClaims(userDetails);

        return Jwts.builder()
                .setClaims(claims)
                .setExpiration(getTokenExpiresIn(expirationFromCreated))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }


    private Claims generateTokenClaims(MyUserDetails userDetails) {
        Claims claims = Jwts.claims().setSubject(userDetails.getName());

        String authorization = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));

        claims.put("auth", authorization);
        claims.put("username", userDetails.getUser().getUsername());
        claims.put("userId", userDetails.getUser().getId());
        String provider = userDetails.getUser().getProvider().getValue();
        claims.put("provider", provider);
        claims.put("role", authorization);

        return claims;
    }


    private Date getTokenExpiresIn(long nowToAfterSecond) {
        long now = new Date().getTime();
        return new Date(now + nowToAfterSecond);
    }

    public boolean validateToken(String token) {
        try {
            // JWT 토큰 파싱 (유효한 서명 및 형식인지 검사)
            Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token);
            return true;
        } catch (SignatureException e) {
            // io.jsonwebtoken.security.SignatureException — 위 SecurityException(java.lang)으로는
            // 잡히지 않아 500으로 새던 예외다 (A-0)
            log.warn("[auth-jwt] JWT 서명 검증 실패 — 위조 또는 시크릿 불일치");
        } catch (SecurityException | MalformedJwtException e) {
            log.warn("[auth-jwt] JWT 형식 오류");
        } catch (ExpiredJwtException e) {
            log.warn("[auth-jwt] JWT 만료 exp={}", e.getClaims() == null ? "unknown" : e.getClaims().getExpiration());
        } catch (UnsupportedJwtException e) {
            log.warn("[auth-jwt] 지원하지 않는 JWT");
        } catch (IllegalArgumentException e) {
            log.warn("[auth-jwt] JWT 값이 비어 있음");
        } catch (JwtException e) {
            // jjwt 예외의 공통 부모 — 새 예외 타입이 생겨도 500으로 새지 않게 하는 최후 방어
            log.warn("[auth-jwt] JWT 검증 실패 {}", e.getClass().getSimpleName());
        }
        return false;
    }



    public Long getUserId(String token) {
        Claims claims = parseClaims(token);
        return claims.get("userId", Long.class);
    }

    public String getUsername(String token) {
        Claims claims = parseClaims(token);
        return claims.get("username", String.class);
    }

    public String getRole(String token) {
        Claims claims = parseClaims(token);
        return claims.get("auth", String.class); // 여러 권한이 있을 경우, ","로 구분됨
    }

    public Claims parseClaims(String token) {
        try {
            return Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
        } catch (ExpiredJwtException e) {
            return e.getClaims(); // 만료된 토큰에서도 Claims는 가져올 수 있음
        } catch (Exception e) {
            throw new RuntimeException("Invalid JWT Token", e);
        }
    }

    public String resolveAccessToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }

    public String resolveRefreshToken(HttpServletRequest request) {
        if (request.getCookies() == null) return null;

        Optional<Cookie> refreshTokenCookie = Arrays.stream(request.getCookies())
                .filter(cookie -> "refreshToken".equals(cookie.getName()))
                .findFirst();

        return refreshTokenCookie.map(Cookie::getValue).orElse(null);
    }
}
