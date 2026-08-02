package com.example.toyauth.app.auth.service;

import com.example.toyauth.app.auth.domain.dto.LoginResponseDto;
import com.example.toyauth.app.auth.domain.dto.OAuth2UserProfile;
import com.example.toyauth.app.common.enumuration.OAuthAttributes;
import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.exception.RestApiException;
import com.example.toyauth.app.common.exception.impl.AuthErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Naver 네이티브 SDK 로그인 처리.
 *
 * OIDC 가 아니므로 id_token 검증이 아니라 access_token 으로 Naver 사용자 정보 API 를 호출해 검증한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NaverNativeAuthService {

    private static final String NAVER_USER_INFO_URI = "https://openapi.naver.com/v1/nid/me";
    private static final String NAVER_RESPONSE_OK = "00";

    private final NativeLoginIssuer issuer;

    private final RestClient restClient = RestClient.create();

    public LoginResponseDto loginWithAccessToken(String accessToken, HttpServletResponse response) {
        log.info("[auth-login] Naver 네이티브 로그인 진입");
        Map<String, Object> body = fetchUserInfo(accessToken);

        if (!NAVER_RESPONSE_OK.equals(String.valueOf(body.get("resultcode")))) {
            log.warn("[auth-login] Naver 사용자 정보 조회 실패: {}", body);
            throw new RestApiException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        log.info("[auth-login] Naver /v1/nid/me 호출 성공");
        // OAuthAttributes.NAVER 는 최상위 attribute 에서 "response" 를 꺼내서 매핑한다.
        OAuth2UserProfile profile = OAuthAttributes.extract(Provider.NAVER.getValue(), body);
        return issuer.issue(profile, response);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> fetchUserInfo(String accessToken) {
        try {
            return restClient.get()
                .uri(NAVER_USER_INFO_URI)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve()
                .onStatus(HttpStatusCode::isError, (req, res) -> {
                    log.warn("[auth-login] Naver userinfo HTTP {} : {}", res.getStatusCode(), res.getStatusText());
                    throw new RestApiException(AuthErrorCode.INVALID_REFRESH_TOKEN);
                })
                .body(Map.class);
        } catch (RestClientException e) {
            log.warn("[auth-login] Naver userinfo 호출 실패: {}", e.getMessage());
            throw new RestApiException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }
    }
}
