package com.example.toyauth.app.auth.domain.dto;


import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequestDto(

    @Email(message = "이메일 형식에 맞지 않습니다.")
    @Schema(title = "이메일", description = "이메일")
    String email,

    @NotBlank(message = "비밀번호는 공백일 수 없습니다.")
    @Schema(title = "비밀번호", description = "비밀번호")
    String password)
{


}

