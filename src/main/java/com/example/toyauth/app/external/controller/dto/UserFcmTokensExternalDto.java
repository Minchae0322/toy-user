package com.example.toyauth.app.external.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 외부(chat-service 등)에서 다건 사용자 FCM 토큰 조회 시의 응답 항목.
 *
 * <p>다건 응답을 {@code Map<Long, List<String>>} 으로 주면 JSON 키가 문자열로 직렬화되어
 * 호출자 측 타입 매핑이 어색해진다. 명시적 항목 record 로 두어 호출자 코드가
 * userId 매핑을 안전하게 풀도록 한다.
 */
@Schema(description = "사용자별 FCM 토큰 묶음")
public record UserFcmTokensExternalDto(

    @Schema(description = "사용자 아이디")
    Long userId,

    @Schema(description = "사용자가 등록한 활성 FCM 토큰 목록")
    List<String> tokens
) {
}
