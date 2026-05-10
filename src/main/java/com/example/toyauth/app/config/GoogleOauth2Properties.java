package com.example.toyauth.app.config;

import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.oauth2.google")
public class GoogleOauth2Properties {

    /**
     * 네이티브 로그인 엔드포인트에서 허용할 id_token 의 audience 목록.
     *
     * Google Cloud Console 의 OAuth 2.0 클라이언트 ID 들 (iOS / Android / Web 별도 발급).
     */
    private List<String> audiences = List.of();
}
