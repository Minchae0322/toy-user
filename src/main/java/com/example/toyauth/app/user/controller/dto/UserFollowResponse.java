package com.example.toyauth.app.user.controller.dto;

import com.example.toyauth.app.follow.domain.Follow;
import com.example.toyauth.app.user.domain.User;
import com.example.toyauth.app.user.domain.UserAttachmentFile;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import lombok.Builder;

public abstract class UserFollowResponse {

  @Schema(description = "팔로우 유저 정보")
  public record FollowUserInfo(
      @Schema(description = "유저 ID", example = "1")
      @NotNull
      Long userId,

      @Schema(description = "닉네임", example = "john_doe")
      @NotBlank
      String nickname,

      @Schema(description = "프로필 이미지 URL", example = "https://cdn.example.com/profile/1.jpg")
      String profileImageUrl
  ) {

    public static FollowUserInfo from(User user) {
      return new FollowUserInfo(
          user.getId(),
          user.getNickname(),
          user.getUserProfiles().stream()
              .filter(UserAttachmentFile::getIsPrimary)
              .map(UserAttachmentFile::getFileUrl)
              .findFirst().orElse(null)
      );
    }}

  @Schema(description = "팔로잉 목록 응답")
  public record FollowingListResponse(
      @Schema(description = "팔로잉 목록")
      @NotNull
      List<FollowUserInfo> followings,

      @Schema(description = "전체 팔로잉 수", example = "150")
      @PositiveOrZero
      int totalCount,

      @Schema(description = "다음 페이지 커서 (없으면 null)", example = "123")
      Long nextCursor,

      @Schema(description = "다음 페이지 존재 여부", example = "true")
      boolean hasNext
  ) {
    public static FollowingListResponse of(List<Follow> followers, Integer requestSize) {
      boolean hasNext = followers.size() > requestSize;

      List<Follow> result = hasNext ? followers.subList(0, requestSize) : followers;
      Long nextCursor = hasNext ? result.get(result.size() - 1).getId() : null;

      return new FollowingListResponse(
          result.stream()
              .map(f -> FollowUserInfo.from(f.getFollowing()))
              .toList(),
          result.size(),
          nextCursor,
          hasNext
      );

    }

  }

  @Schema(description = "팔로워 목록 응답")
  @Builder
  public record FollowerListResponse(
      @Schema(description = "팔로워 목록")
      @NotNull
      List<FollowUserInfo> followers,

      @Schema(description = "전체 팔로워 수", example = "320")
      @PositiveOrZero
      int totalCount,

      @Schema(description = "다음 페이지 커서 (없으면 null)", example = "456")
      Long nextCursor,

      @Schema(description = "다음 페이지 존재 여부", example = "false")
      boolean hasNext
  ) {

    public static FollowerListResponse of(List<Follow> followers, Integer requestSize) {
      boolean hasNext = followers.size() > requestSize;

      List<Follow> result = hasNext ? followers.subList(0, requestSize) : followers;
      Long nextCursor = hasNext ? result.get(result.size() - 1).getId() : null;

      return new FollowerListResponse(
          result.stream()
              .map(f -> FollowUserInfo.from(f.getFollower()))
              .toList(),
          result.size(),
          nextCursor,
          hasNext
      );

    }


  }

  @Schema(description = "팔로우 토글 응답")
  public record FollowToggleResponse(
      @Schema(description = "팔로우 여부", example = "true")
      boolean isFollowing,

      @Schema(description = "대상 유저의 팔로워 수", example = "100")
      @PositiveOrZero
      int followerCount
  ) {}
}
