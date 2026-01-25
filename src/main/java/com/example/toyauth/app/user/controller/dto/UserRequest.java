package com.example.toyauth.app.user.controller.dto;

import com.example.toyauth.app.file.controller.dto.AttachmentFileRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public abstract class UserRequest {


  public record UserPasswordChangeDto (

      @NotBlank(message = "이전 비밀번호는 공백 일 수 없습니다.")
      @Schema(title = "이전 비밀번호 ", description = "비밀번호")
      String oldPassword,

      @NotBlank(message = "새로운 비밀 번호는 공백 일 수 없습니다.")
      @Schema(title = "새 비밀번호 ", description = "새 비밀번호")
      String newPassword

  ) implements EncodableDto {

    @Override
    public String getPassword() {
      return newPassword;
    }
  }

  public record UserProfileUpdate(

      @Schema(title = "변경 닉네임", description = "변경 닉네임")
      String nickname,

      @Positive(message = "프로필 이미지 아이디는 양수의 값이어야 합니다.")
      @Schema(title = "프로필 이미지 아이디", description = "프로필 이미지 아이디")
      AttachmentFileRequest.AttachmentInfo profileImgInfo,

      @Schema(title = "사용자 소개", description = "사용자 소개")
      String description

  ) {
  }
}
