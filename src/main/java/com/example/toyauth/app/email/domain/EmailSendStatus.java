package com.example.toyauth.app.email.domain;

import java.util.Arrays;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 이메일 발송 상태
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public enum EmailSendStatus {

    PENDING("PENDING", "발송 요청 직후, 비동기 처리 대기 중"),
    SUCCESS("SUCCESS", "SMTP 전송 성공"),
    FAILED("FAILED", "재시도 모두 실패"),
    ;

    private String title;
    private String description;

    public static EmailSendStatus ofCode(String inputCode) {
        return Arrays.stream(values())
            .filter(v -> v.title.equals(inputCode))
            .findAny()
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        String.format("EmailSendStatus code 값이 올바르지 않습니다. 입력 값 : %s", inputCode)));
    }
}
