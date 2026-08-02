package com.example.toyauth.app.common.handler;

import com.example.toyauth.app.config.AppleOauth2RequestResolverConfig;
import com.example.toyauth.app.config.Oauth2Properties;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Getter
@RequiredArgsConstructor
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    private final Oauth2Properties oauth2Properties;
    private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException, ServletException {
        String errorCode = exception instanceof OAuth2AuthenticationException oauth2Ex
            ? oauth2Ex.getError().getErrorCode()
            : "authentication_failed";

        log.warn("[auth-login] OAuth2 로그인 실패: error={} message={}", errorCode, exception.getMessage());

        String platform = consumePlatformFromSession(request);
        if (platform != null) {
            String redirectUrl = UriComponentsBuilder
                .fromUri(URI.create(oauth2Properties.getMobileCallbackUrl()))
                .queryParam("error", errorCode)
                .build()
                .toUriString();
            redirectStrategy.sendRedirect(request, response, redirectUrl);
            return;
        }

        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    }

    private String consumePlatformFromSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return null;
        Object platform = session.getAttribute(AppleOauth2RequestResolverConfig.PLATFORM_SESSION_KEY);
        if (platform == null) return null;
        session.removeAttribute(AppleOauth2RequestResolverConfig.PLATFORM_SESSION_KEY);
        return platform.toString();
    }
}
