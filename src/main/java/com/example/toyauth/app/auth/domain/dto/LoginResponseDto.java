package com.example.toyauth.app.auth.domain.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class LoginResponseDto {
  private String accessToken;
  // 개인정보 처리방침 동의가 필요한지 여부 (신규 가입자 또는 약관 버전 outdated). 프론트가 동의 화면 분기에 사용.
  private boolean consentRequired;
}