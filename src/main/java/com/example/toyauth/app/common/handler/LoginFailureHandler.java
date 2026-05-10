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
        if (exception instanceof OAuth2AuthenticationException oauth2Ex) {
            log.warn("OAuth2 로그인 실패: error={} description={}",
                oauth2Ex.getError().getErrorCode(),
                oauth2Ex.getError().getDescription());
        } else {
            log.warn("OAuth2 로그인 실패: {}", exception.getMessage());
        }
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    }
}
