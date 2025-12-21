package com.example.toyauth.app.auth.domain.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TokenReissueResponseDto {
  private String accessToken;

  public static TokenReissueResponseDto of(String accessToken) {
    return TokenReissueResponseDto.builder()
        .accessToken(accessToken)
        .build();
  }
}
