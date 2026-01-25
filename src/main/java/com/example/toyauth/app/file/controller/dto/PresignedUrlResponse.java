package com.example.toyauth.app.file.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@Schema(description = "Presigned URL 응답")
public class PresignedUrlResponse {

  @Schema(
      description = "S3 업로드/다운로드용 Presigned URL",
      example = "https://bucket.s3.ap-northeast-2.amazonaws.com/uploads/2025/01/25/abc123.jpg?X-Amz-Algorithm=..."
  )
  private String presignedUrl;

  @Schema(
      description = "S3 객체 키 (전체 경로)",
      example = "uploads/2025/01/25/550e8400-e29b-41d4-a716-446655440000.jpg"
  )
  private String s3Key;

  @Schema(
      description = "저장된 파일명 (UUID 기반)",
      example = "550e8400-e29b-41d4-a716-446655440000.jpg"
  )
  private String storeFileName;

  @Schema(
      description = "URL 만료 시간 (초)",
      example = "300"
  )
  private long expiresInSeconds;
}
