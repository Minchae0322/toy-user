package com.example.toyauth.app.user.fcm.repository;

import com.example.toyauth.app.user.fcm.domain.FcmToken;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FcmTokenRepository extends JpaRepository<FcmToken, Long> {

    /**
     * UPSERT 시 row 식별에 사용. (user_id, device_id) UNIQUE 라 0 또는 1 row.
     */
    Optional<FcmToken> findByUserIdAndDeviceId(Long userId, String deviceId);

    /**
     * 토큰 충돌 해소용. 같은 token 이 다른 row 에 살아있는지 확인.
     */
    Optional<FcmToken> findByToken(String token);

    /**
     * 로그아웃 시 본인 소유 토큰 row 를 찾기 위해 사용. (user_id, token) 매칭.
     *
     * <p>바로 delete 하지 않고 entity 를 가져오는 이유: chat-service 동기화 이벤트 페이로드에
     * deviceId/platform 이 필요하므로 row 를 보고 정보를 캡처한 뒤 삭제한다.
     */
    Optional<FcmToken> findByUserIdAndToken(Long userId, String token);

    /**
     * 단일 사용자의 모든 토큰 조회 — 외부 사용자 단건 조회 시 사용.
     */
    List<FcmToken> findAllByUserId(Long userId);

    /**
     * 외부 사용자 다건 조회 시 N+1 을 피하기 위한 일괄 조회.
     */
    List<FcmToken> findAllByUserIdIn(Collection<Long> userIds);
}
