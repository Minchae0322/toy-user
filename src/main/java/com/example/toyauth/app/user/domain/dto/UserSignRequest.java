package com.example.toyauth.app.user.domain.dto;

import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.common.util.RandomNicknameUtil;
import com.example.toyauth.app.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public abstract class UserSignRequest {

  @Schema(title = "이메일 인증 요청")
  public record EmailVerificationRequest(
      @Schema(description = "이메일", example = "user@example.com")
      @NotBlank(message = "이메일은 필수입니다")
      @Email(message = "올바른 이메일 형식이 아닙니다")
      String email
  ) {
  }

  @Schema(title = "인증 코드 확인 요청")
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

  @Schema(title = "회원가입 요청")
  public record SignupRequest (
      @Schema(description = "이메일", example = "user@example.com")
      @NotBlank(message = "이메일은 필수입니다")
      @Email(message = "올바른 이메일 형식이 아닙니다")
      String email,

      @Schema(description = "비밀번호 (8~20자, 영문+숫자+특수문자)", example = "password123!")
      @NotBlank(message = "비밀번호는 필수입니다")
      @Pattern(
          regexp = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[@$!%*#?&])[A-Za-z\\d@$!%*#?&]{8,20}$",
          message = "비밀번호는 8~20자의 영문, 숫자, 특수문자를 포함해야 합니다"
      )
      String password,

      @Schema(description = "이메일 인증 토큰")
      @NotBlank(message = "이메일 인증이 필요합니다")
      String verificationToken
  ) implements EncodableDto {

    public User toEntity() {
      return User.builder()
          .username(email)
          .role(Role.USER)
          .email(email)
          .nickname(RandomNicknameUtil.generateRandomNickname())
          .provider(Provider.COMMON)
          .activated(true)
          .build();
    }

    @Override
    public String getPassword() {
      return this.password;
    }
  }

  @Schema(title = "로그인 요청")
  public record SigninRequest(
      @Schema(description = "이메일", example = "user@example.com")
      @NotBlank(message = "이메일은 필수입니다")
      @Email(message = "올바른 이메일 형식이 아닙니다")
      String email,

      @Schema(description = "비밀번호")
      @NotBlank(message = "비밀번호는 필수입니다")
      String password
  ) {
  }
}