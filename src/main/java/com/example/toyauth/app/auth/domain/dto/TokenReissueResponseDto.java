package com.example.toyauth.app.auth.domain.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TokenReissueResponseDto {
  private String accessToken;
  // 개인정보 처리방침 동의가 필요한지 여부. 약관 버전 갱신 후 재발급 시점에 재동의 유도용.
  private boolean consentRequired;

  public static TokenReissueResponseDto of(String accessToken, boolean consentRequired) {
    return TokenReissueResponseDto.builder()
        .accessToken(accessToken)
        .consentRequired(consentRequired)
        .build();
  }
}
