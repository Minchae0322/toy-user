package com.example.toyauth.app.external.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 외부(chat-service 등) 시스템이 다건 사용자 알림 설정을 조회할 때의 요청 body.
 *
 * <p>{@code userIds} 를 URL query string 으로 보내면 길이 제한(브라우저/프록시 환경에 따라
 * 2~16KB) 에 걸릴 수 있고, DB IN 절도 사이즈가 너무 크면 plan 이 깨진다. 그래서
 * POST + body 로 받고, 서버 측에서 {@code @Size(max=1000)} 으로 안전장치를 둔다.
 *
 * <p>1000 초과 batch 는 호출자(chat-service)가 chunk 처리해야 한다.
 */
@Schema(description = "다건 알림 설정 조회 요청")
public record NotificationSettingsBatchRequest(

    @Schema(description = "조회할 사용자 ID 목록 (1~1000)")
    @NotEmpty
    @Size(max = 1000)
    List<Long> userIds
) {
}
