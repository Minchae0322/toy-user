package com.example.toyauth.app.user.domain.dto;

import com.example.toyauth.app.common.enumuration.Provider;
import com.example.toyauth.app.common.enumuration.Role;
import com.example.toyauth.app.file.domain.dto.AttachmentFileResponse;
import com.example.toyauth.app.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class UserReponse {


    @Getter
    @Builder
    @Schema(title = "유저 프로필")
    public static class UserProfile {

        @Schema(description = "사용자 아이디")
        private Long userId;

        @Schema(description = "사용자 닉네임")
        private String nickname;

        @Schema(description = "사용자 소개")
        private String description;
        
        @Schema(description = "팔로워 수")
        private Integer followerCount;
        
        @Schema(description = "팔로잉 수")
        private Integer followingCount;

        @Schema(description = "팔로잉 여부")
        private Boolean isFollowing;

        @Schema(description = "프로필 사진")
        private AttachmentFileResponse profilePicture;

        @Schema(description = "계정 생성 일")
        private LocalDateTime createdAt;

        @Schema(description = "계정 정보 수정일")
        private LocalDateTime updatedAt;


        public static UserReponse.UserProfile of(User user, Boolean isFollowing) {
            return UserProfile.builder()
                .userId(user.getId())
                .nickname(user.getNickname())
                .description(user.getDescription())
                .followerCount(user.getFollowers().size())
                .followingCount(user.getFollowings().size())
                .isFollowing(isFollowing)
                .profilePicture(user.getAttachmentFile().stream()
                    .findFirst()
                    .map(AttachmentFileResponse::from)
                    .orElse(null))
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .build();
        }

    }

    @Data
    @Builder
    @AllArgsConstructor
    public static class FollowToggle {
        private boolean isFollowing;  // 현재 팔로우 상태
    }


    @Getter
    @Builder
    public static class Get {

        @Schema(description = "사용자 아이디")
        private Long userId;

        @Schema(description = "사용자 닉네임")
        private String nickname;

        @Schema(description = "유저 권한")
        private Role role;

        @Schema(description = "로그인 플랫폼")
        private Provider provider;

        @Schema(description = "계정 생성 일")
        private LocalDateTime createdAt;

        @Schema(description = "계정 정보 수정일")
        private LocalDateTime updatedAt;


        public static UserReponse.Get of(User user) {
            return UserReponse.Get.builder()
                    .userId(user.getId())
                    .nickname(user.getNickname())
                    .role(user.getRole())
                    .provider(user.getProvider())
                    .createdAt(user.getCreatedAt())
                    .updatedAt(user.getUpdatedAt())
                    .build();
        }
    }


}
