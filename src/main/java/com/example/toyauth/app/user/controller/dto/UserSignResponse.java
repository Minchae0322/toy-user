package com.example.toyauth.app.user.controller.dto;

import com.example.toyauth.app.user.domain.User;
import lombok.Builder;

public abstract class UserSignResponse {

  /**
   * 회원가입 응답
   */
  @Builder
  public record SignupResponse(
      Long userId,
      String email,
      String nickname,
      String role
  ) {
    public static SignupResponse from(User user) {
      return SignupResponse.builder()
          .userId(user.getId())
          .email(user.getEmail())
          .nickname(user.getNickname())
          .role(user.getRole().name())
          .build();
    }
  }
}
