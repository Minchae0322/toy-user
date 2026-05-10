package com.example.toyauth.app.common.handler;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import java.io.IOException;
import org.springframework.stereotype.Component;

@Slf4j
@Getter
@RequiredArgsConstructor
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException, ServletException {
        log.error("OAuth2 콜백 진입 정보: method={} uri={} contentType={} paramKeys={} jsessionidPresent={}",
            request.getMethod(),
            request.getRequestURI(),
            request.getContentType(),
            request.getParameterMap().keySet(),
            request.getCookies() != null && java.util.Arrays.stream(request.getCookies())
                .anyMatch(c -> "JSESSIONID".equals(c.getName())));

        if (exception instanceof OAuth2AuthenticationException oauth2Ex) {
            log.error("OAuth2 로그인 실패: error={} description={} uri={}",
                oauth2Ex.getError().getErrorCode(),
                oauth2Ex.getError().getDescription(),
                oauth2Ex.getError().getUri(),
                exception);
        } else {
            log.error("OAuth2 로그인 실패: {}", exception.getMessage(), exception);
        }
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    }
}
