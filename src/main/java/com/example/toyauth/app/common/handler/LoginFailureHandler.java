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
        // 모든 헤더 덤프
        StringBuilder headers = new StringBuilder();
        java.util.Enumeration<String> headerNames = request.getHeaderNames();
        while (headerNames.hasMoreElements()) {
            String name = headerNames.nextElement();
            // Authorization, Cookie 같은 민감정보는 마스킹
            String value = name.equalsIgnoreCase("cookie") || name.equalsIgnoreCase("authorization")
                ? "[" + (request.getHeader(name) == null ? 0 : request.getHeader(name).length()) + " chars]"
                : request.getHeader(name);
            headers.append(name).append("=").append(value).append("; ");
        }

        // 모든 파라미터 (값 길이만, 민감해질 수 있어 값 자체는 안 찍음)
        StringBuilder params = new StringBuilder();
        request.getParameterMap().forEach((k, v) ->
            params.append(k).append("(len=").append(v[0] == null ? 0 : v[0].length()).append("); "));

        log.error("OAuth2 콜백 진입 정보: method={} uri={} queryString={} contentType={} contentLength={} remoteAddr={} userAgent={} referer={} paramKeys={} jsessionidPresent={} headers=[{}] params=[{}]",
            request.getMethod(),
            request.getRequestURI(),
            request.getQueryString(),
            request.getContentType(),
            request.getContentLength(),
            request.getRemoteAddr(),
            request.getHeader("User-Agent"),
            request.getHeader("Referer"),
            request.getParameterMap().keySet(),
            request.getCookies() != null && java.util.Arrays.stream(request.getCookies())
                .anyMatch(c -> "JSESSIONID".equals(c.getName())),
            headers,
            params);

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
