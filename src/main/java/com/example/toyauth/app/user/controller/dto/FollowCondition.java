package com.example.toyauth.app.user.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class FollowCondition {

  @Schema(description = "팔로잉 검색 조건")
  public record FollowingSearch(
      @Schema(description = "대상 유저 ID", example = "1")
      @NotNull
      Long userId,

      @Schema(description = "커서 (마지막 followId)", example = "123")
      Long cursor,

      @Schema(description = "조회 개수", example = "20", defaultValue = "20")
      @Positive
      @Max(100)
      Integer size
  ) {
    public int limit() {
      return size + 1;
    }
  }

  @Schema(description = "팔로워 검색 조건")
  public record FollowerSearch(
      @Schema(description = "대상 유저 ID", example = "1")
      @NotNull
      Long userId,

      @Schema(description = "커서 (마지막 followId)", example = "456")
      Long cursor,

      @Schema(description = "조회 개수", example = "20", defaultValue = "20")
      @Positive
      @Max(100)
      Integer size
  ) {

    public int limit() {
      return size + 1;
    }


  }

}
