package com.example.toyauth.app.common.filter;

import com.example.toyauth.app.auth.domain.MyUserDetails;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.UserErrorCode;
import com.example.toyauth.app.common.util.JwtProvider;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;


@Component
@RequiredArgsConstructor
@Slf4j
public class JwtFilter extends OncePerRequestFilter {

    private static final String MDC_USER_ID = "userId";

    private final JwtProvider tokenProvider;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String token = tokenProvider.resolveAccessToken(request);

        if (StringUtils.hasText(token) && tokenProvider.validateToken(token)) {
            Long userId = tokenProvider.getUserId(token);

            User user = userRepository.findById(userId)
                .orElseThrow(() -> {
                    // 필터에서 던지면 ControllerAdvice에 안 잡히고 컨테이너 500으로 나간다 —
                    // 그 경로는 traceId 없는 ERROR만 남으므로 사유를 여기서 남긴다
                    log.warn("[auth-jwt] 토큰은 유효하나 사용자가 없음 userId={}", userId);
                    return new RestApiException(UserErrorCode.USER_NOT_FOUND);
                });

            MyUserDetails userDetails = MyUserDetails.fromUser(user);

            if (userDetails != null) {
                UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }

            MDC.put(MDC_USER_ID, String.valueOf(userId));
        }

        try {
            // 선택적 인증 경로는 JWT 없어도 통과
            if (isOptionalAuthPath(request.getRequestURI())) {
                filterChain.doFilter(request, response);
                return;
            }

            // 필수 인증 경로는 인증 정보 있어야 통과
            if (SecurityContextHolder.getContext().getAuthentication() != null) {
                filterChain.doFilter(request, response);
                return;
            }

            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        } finally {
            MDC.remove(MDC_USER_ID);
        }
    }

    private boolean isOptionalAuthPath(String path) {
        return path.matches("/api/user/\\d+/profile");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();

        return path.startsWith("/api/login")
            || path.equals("/api/user")
            || path.startsWith("/api/uploads")
            || path.startsWith("/api/user/auth")
            || path.startsWith("/api/external/")
            || path.startsWith("/api/oauth2")
            || path.startsWith("/api/swagger-ui/")
            || path.startsWith("/api/v3/api-docs")
            || path.startsWith("/api/swagger-resources/")
            || path.startsWith("/api/webjars/")
            || path.startsWith("/api/reissue")
            || path.startsWith("/api/diagnostics/")
            || path.startsWith("/api/actuator/")
            // 관리 포트(8090) 의 actuator 는 /api prefix 가 없다. JwtFilter 는 @Component 로 등록돼
            // 양쪽 서블릿 컨텍스트에 모두 붙으므로 여기서 명시적으로 제외해야 readiness/liveness probe 가 200 을 받는다.
            || path.startsWith("/actuator/");
    }


}

