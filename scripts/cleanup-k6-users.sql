-- k6 부하 테스트 유저 300명 정리 (MySQL)
-- k6user*@loadtest.local prefix 로만 삭제. 다른 유저 영향 없음.
--
-- 순서: FK 참조 테이블 먼저 정리 후 tb_user 삭제.
-- FK 위반 에러 나면 해당 테이블 명 확인해서 아래 목록에 추가 후 재실행.

-- 0) 대상 확인
SELECT id FROM tb_user WHERE username LIKE 'k6user%@loadtest.local';
SELECT COUNT(*) AS to_delete FROM tb_user WHERE username LIKE 'k6user%@loadtest.local';

-- 1) refresh_token
DELETE rt FROM refresh_token rt
JOIN tb_user u ON u.id = rt.user_id
WHERE u.username LIKE 'k6user%@loadtest.local';

-- 2) follow (양방향)
DELETE FROM tb_follow
WHERE follower_id  IN (SELECT id FROM tb_user WHERE username LIKE 'k6user%@loadtest.local')
   OR following_id IN (SELECT id FROM tb_user WHERE username LIKE 'k6user%@loadtest.local');

-- 3) user_region
DELETE FROM tb_user_region
WHERE user_id IN (SELECT id FROM tb_user WHERE username LIKE 'k6user%@loadtest.local');

-- 4) user_attachment_file (프로필 이미지)
DELETE FROM tb_user_attachment_file
WHERE user_id IN (SELECT id FROM tb_user WHERE username LIKE 'k6user%@loadtest.local');

-- 5) fcm token / notification 등 그 외 참조가 있으면 여기 추가
-- DELETE FROM tb_fcm_token WHERE user_id IN (...);
-- DELETE FROM tb_notification WHERE user_id IN (...);

-- 6) 최종 삭제
DELETE FROM tb_user WHERE username LIKE 'k6user%@loadtest.local';

-- 7) 확인 (0 이어야 함)
SELECT COUNT(*) AS remaining FROM tb_user WHERE username LIKE 'k6user%@loadtest.local';
