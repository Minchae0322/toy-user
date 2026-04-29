package com.example.toyauth.app.email.domain;

import java.util.Arrays;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 이메일 발송 유형
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public enum EmailSendType {

    VERIFICATION("VERIFICATION", "회원가입용 인증 코드"),
    PASSWORD_RESET("PASSWORD_RESET", "비밀번호 재설정"),
    ;

    private String title;
    private String description;

    public static EmailSendType ofCode(String inputCode) {
        return Arrays.stream(values())
            .filter(v -> v.title.equals(inputCode))
            .findAny()
            .orElseThrow(
                () ->
                    new IllegalArgumentException(
                        String.format("EmailSendType code 값이 올바르지 않습니다. 입력 값 : %s", inputCode)));
    }
}
