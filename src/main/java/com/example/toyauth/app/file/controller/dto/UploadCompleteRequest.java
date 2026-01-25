package com.example.toyauth.app.file.controller.dto;

import lombok.Builder;
import lombok.Getter;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Presigned URL 업로드 완료 요청")
public class UploadCompleteRequest {

  @NotBlank(message = "S3 키는 필수입니다.")
  @Schema(description = "S3 객체 키 (업로드 URL 발급 시 응답받은 값)",
      example = "uploads/2025/01/25/550e8400-e29b-41d4-a716-446655440000.jpg",
      required = true
  )
  private String s3Key;

  @NotBlank(message = "저장 파일명은 필수입니다.")
  @Schema(
      description = "저장 파일명 (업로드 URL 발급 시 응답받은 값)",
      example = "550e8400-e29b-41d4-a716-446655440000.jpg",
      required = true
  )
  private String storeFileName;

  @NotBlank(message = "원본 파일명은 필수입니다.")
  @Schema(
      description = "원본 파일명",
      example = "내문서.pdf",
      required = true
  )
  private String originalFileName;

  @NotBlank(message = "파일 코드는 필수입니다.")
  @Schema(
      description = "파일 분류 코드",
      example = "PROFILE_IMAGE",
      required = true
  )
  private String fileCode;

  @Schema(
      description = "파일 설명",
      example = "사용자 프로필 이미지"
  )
  private String fileExplain;
}