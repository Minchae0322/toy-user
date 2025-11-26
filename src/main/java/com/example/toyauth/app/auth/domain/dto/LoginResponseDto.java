package com.example.toyauth.app.auth.domain.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class LoginResponseDto {
  private String accessToken;
}