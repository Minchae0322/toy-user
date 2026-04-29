package com.example.toyauth.app.user.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public abstract class PasswordResetRequest {

    @Schema(title = "비밀번호 재설정 코드 발송 요청")
    public record SendCodeRequest(
        @Schema(description = "이메일", example = "user@example.com")
        @NotBlank(message = "이메일은 필수입니다")
        @Email(message = "올바른 이메일 형식이 아닙니다")
        String email
    ) {
    }

    @Schema(title = "비밀번호 재설정 코드 확인 요청")
    public record VerifyCodeRequest(
        @Schema(description = "이메일", example = "user@example.com")
        @NotBlank(message = "이메일은 필수입니다")
        @Email(message = "올바른 이메일 형식이 아닙니다")
        String email,

        @Schema(description = "인증 코드", example = "123456")
        @NotBlank(message = "인증 코드는 필수입니다")
        @Pattern(regexp = "^[0-9]{6}$", message = "인증 코드는 6자리 숫자입니다")
        String code
    ) {
    }

    @Schema(title = "비밀번호 재설정 확정 요청")
    public record ResetRequest(
        @Schema(description = "이메일", example = "user@example.com")
        @NotBlank(message = "이메일은 필수입니다")
        @Email(message = "올바른 이메일 형식이 아닙니다")
        String email,

        @Schema(description = "재설정 토큰 (verify-code 응답값)")
        @NotBlank(message = "재설정 토큰은 필수입니다")
        String token,

        @Schema(description = "새 비밀번호 (8~20자, 영문+숫자+특수문자)", example = "newPassword123!")
        @NotBlank(message = "새 비밀번호는 필수입니다")
        @Pattern(
            regexp = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[@$!%*#?&])[A-Za-z\\d@$!%*#?&]{8,20}$",
            message = "비밀번호는 8~20자의 영문, 숫자, 특수문자를 포함해야 합니다"
        )
        String newPassword
    ) {
    }
}
