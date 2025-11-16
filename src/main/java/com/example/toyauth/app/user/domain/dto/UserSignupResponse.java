package com.example.toyauth.app.user.domain.dto;

import com.example.toyauth.app.user.domain.User;
import lombok.Builder;

public abstract class UserSignupResponse {

  /**
   * 회원가입 응답
   */
  @Builder
  public record Signup(
      Long userId,
      String email,
      String nickname,
      String role
  ) {
    public static Signup from(User user) {
      return Signup.builder()
          .userId(user.getId())
          .email(user.getEmail())
          .nickname(user.getNickname())
          .role(user.getRole().name())
          .build();
    }
  }
}
