package com.example.toyauth.app.common.handler;

import static com.example.toyauth.app.common.util.JwtProvider.REFRESH_TOKEN_EXPIRATION;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.auth.domain.RefreshToken;
import com.example.toyauth.app.auth.repository.RefreshTokenRepository;
import com.example.toyauth.app.common.dto.JwtDto;
import com.example.toyauth.app.common.util.JwtProvider;
import com.example.toyauth.app.config.AppleOauth2RequestResolverConfig;
import com.example.toyauth.app.config.Oauth2Properties;
import com.example.toyauth.app.config.PrivacyPolicyProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;


@Getter
@RequiredArgsConstructor
@Component
@Slf4j
public class LoginSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final JwtProvider jwtProvider;
    private final Oauth2Properties oauth2Properties;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PrivacyPolicyProperties privacyPolicyProperties;

    @Override
    @Transactional
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        JwtDto jwtDto = jwtProvider.generateAccessAndRefreshTokens(authentication);

        String accessToken = jwtDto.getAccessToken();
        String refreshToken = jwtDto.getRefreshToken();

        MyUserDetails userDetails = (MyUserDetails) authentication.getPrincipal();

        refreshTokenRepository.findByUserId(userDetails.getUser().getId()).ifPresentOrElse(
            existRefreshToken -> existRefreshToken.renew(refreshToken,
                getTokenExpiresInAsInstant(REFRESH_TOKEN_EXPIRATION))

            , () -> {
                RefreshToken refreshTokenEntity = createRefreshTokenEntity(authentication,
                    refreshToken);
                refreshTokenRepository.save(refreshTokenEntity);
            });

        boolean consentRequired = userDetails.getUser()
            .isPrivacyPolicyConsentRequired(privacyPolicyProperties.getCurrentVersion());

        String platform = consumePlatformFromSession(request);
        String redirectUrl = platform != null
            ? buildMobileRedirect(accessToken, refreshToken, consentRequired)
            : buildWebRedirect(accessToken, response, refreshToken, consentRequired);

        log.info("[auth-login] redirect to {} (platform={})", redirectUrl, platform);
        getRedirectStrategy().sendRedirect(request, response, redirectUrl);
    }

    private String buildWebRedirect(String accessToken, HttpServletResponse response, String refreshToken, boolean consentRequired) {
        ResponseCookie refreshTokenCookie = ResponseCookie.from("refreshToken", refreshToken)
                .httpOnly(true)
                .secure(true)
                .path("/")
                .maxAge(REFRESH_TOKEN_EXPIRATION)
                .build();
        response.addHeader("Set-Cookie", refreshTokenCookie.toString());

        return UriComponentsBuilder
                .fromUri(URI.create(oauth2Properties.getFrontendCallbackUrl()))
                .queryParam("token", accessToken)
                .queryParam("consentRequired", consentRequired)
                .build()
                .toUriString();
    }

    private String buildMobileRedirect(String accessToken, String refreshToken, boolean consentRequired) {
        // deep link 경유 시 HttpOnly 쿠키는 앱에 전달되지 않으므로 refreshToken 도 query 로 내려준다.
        return UriComponentsBuilder
                .fromUri(URI.create(oauth2Properties.getMobileCallbackUrl()))
                .queryParam("token", accessToken)
                .queryParam("refreshToken", refreshToken)
                .queryParam("consentRequired", consentRequired)
                .build()
                .toUriString();
    }

    private String consumePlatformFromSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return null;
        Object platform = session.getAttribute(AppleOauth2RequestResolverConfig.PLATFORM_SESSION_KEY);
        if (platform == null) return null;
        session.removeAttribute(AppleOauth2RequestResolverConfig.PLATFORM_SESSION_KEY);
        return platform.toString();
    }


    private RefreshToken createRefreshTokenEntity(Authentication authentication, String refreshToken) {
        MyUserDetails userDetails = (MyUserDetails) authentication.getPrincipal();

        return RefreshToken.builder()
            .userId(userDetails.getUser().getId())
            .token(refreshToken)
            .expiryDate(getTokenExpiresInAsInstant(REFRESH_TOKEN_EXPIRATION))
            .build();
    }

    public static Instant getTokenExpiresInAsInstant(long nowToAfterMillis) {
        return Instant.now().plusMillis(nowToAfterMillis);
    }

    /*private void changeUserLoggedIn(Authentication authentication) {
        MyUserDetails myUserDetails = (MyUserDetails) authentication.getPrincipal();
        User user = myUserDetails.getUser();
        user.enable();

        userRepository.save(user);
    }

    private void redirect(HttpServletRequest request, HttpServletResponse response,
                         String accessToken, String refreshToken) throws IOException {

        String uri = createURI(accessToken, refreshToken).toString();
        getRedirectStrategy().sendRedirect(request, response, uri);
    }



    private URI createURI(String accessToken, String refreshToken) {
        MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(ACCESS_TOKEN_PARAM_NAME, accessToken);
        queryParams.add(REFRESH_TOKEN_PARAM_NAME, refreshToken);

        return UriComponentsBuilder
                .newInstance()
                .scheme(HTTP_HTTPS)
                .host(SERVER_URL)
                .port(FRONT_END_PORT_NUM)
                .path("/app")
                .queryParams(queryParams)
                .build()
                .toUri();
    }*/
}
