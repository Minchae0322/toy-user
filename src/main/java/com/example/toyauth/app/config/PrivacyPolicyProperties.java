package com.example.toyauth.app.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.privacy-policy")
public class PrivacyPolicyProperties {
    private String currentVersion;
}
