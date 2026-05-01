package com.example.toyauth.app.user.fcm.domain;

import java.util.Arrays;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * FCM 토큰이 발급된 클라이언트 플랫폼
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public enum FcmTokenPlatform {

    ANDROID("ANDROID", "안드로이드 앱"),
    IOS("IOS", "iOS 앱"),
    WEB("WEB", "웹 브라우저"),
    ;

    private String title;
    private String description;

    public static FcmTokenPlatform ofCode(String inputCode) {
        return Arrays.stream(values())
            .filter(v -> v.title.equals(inputCode))
            .findAny()
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        String.format("FcmTokenPlatform code 값이 올바르지 않습니다. 입력 값 : %s", inputCode)));
    }
}
