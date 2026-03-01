package com.example.toyauth.app.user.controller.dto;

import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.file.controller.dto.AttachmentFileResponse;
import com.example.toyauth.app.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import lombok.Builder;

public abstract class UserResponse {

    @Schema(title = "유저 프로필")
    public record UserProfile(
        @Schema(description = "사용자 아이디") Long userId,
        @Schema(description = "사용자 닉네임") String nickname,
        @Schema(description = "사용자 소개") String description,
        @Schema(description = "팔로워 수") Integer followerCount,
        @Schema(description = "팔로잉 수") Integer followingCount,
        @Schema(description = "팔로잉 여부") Boolean isFollowing,
        @Schema(description = "사용자 이메일") String email,
        @Schema(description = "프로필 사진") AttachmentFileResponse profilePicture,
        @Schema(description = "계정 생성 일") LocalDateTime createdAt,
        @Schema(description = "계정 정보 수정일") LocalDateTime updatedAt
    ) {
        public static UserProfile of(User user, Boolean isFollowing) {
            return new UserProfile(
                user.getId(),
                user.getNickname(),
                user.getDescription(),
                user.getFollowers().size(),
                user.getFollowings().size(),
                isFollowing,
                user.getEmail(),
                user.getUserProfiles().stream()
                    .filter(userAttachmentFile -> Boolean.TRUE.equals(
                        userAttachmentFile.getIsPrimary()))
                    .map(AttachmentFileResponse::of)
                    .findFirst()
                    .orElse(null),
                user.getCreatedAt(),
                user.getUpdatedAt()
            );
        }
    }

    @Builder
    public record FollowToggle(
        boolean isFollowing
    ) {
    }

    public record Get(
        @Schema(description = "사용자 아이디") Long userId,
        @Schema(description = "사용자 닉네임") String nickname,
        @Schema(description = "유저 권한") Role role,
        @Schema(description = "로그인 플랫폼") Provider provider,
        @Schema(description = "계정 생성 일") LocalDateTime createdAt,
        @Schema(description = "계정 정보 수정일") LocalDateTime updatedAt,
        @Schema(description = "사용자 이메일") String email
    ) {
        public static Get of(User user) {
            return new Get(
                    user.getId(),
                    user.getNickname(),
                    user.getRole(),
                    user.getProvider(),
                    user.getCreatedAt(),
                    user.getUpdatedAt(),
                    user.getEmail()
            );
        }
    }
}