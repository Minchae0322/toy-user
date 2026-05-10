package com.example.toyauth.app.config;

import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.oauth2.apple")
public class AppleOauth2Properties {

    private String teamId;
    private String keyId;
    private String clientId;
    private String privateKey;

    /**
     * 네이티브 로그인 엔드포인트에서 허용할 identity_token 의 audience 목록.
     *
     * Why: iOS Capacitor 플러그인은 Bundle ID 를, Android/웹 흐름은 Service ID 를 aud 로 보낸다.
     */
    private List<String> audiences = List.of();
}
