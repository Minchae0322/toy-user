package com.example.toyauth.app.user.controller.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class UserEncodeDto {

    private String encryptedPassword;
}
