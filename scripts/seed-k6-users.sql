-- k6 부하 테스트용 유저 300명 seed (MySQL 8+)
-- 실행 전 반드시 카운트 0 확인:
--   SELECT COUNT(*) FROM tb_user WHERE username LIKE 'k6user%@loadtest.local';
--
-- 비밀번호 평문: k6-test-pw!   (BCrypt cost=10)
-- 로그인: POST /api/login  { "email": "k6user1@loadtest.local", "password": "k6-test-pw!" }
--
-- 종료 후 반드시 cleanup-k6-users.sql 실행.

INSERT INTO tb_user
    (username, password, email, nickname, role, activated, provider,
     privacy_policy_version, privacy_policy_agreed_at, created_at, updated_at)
WITH RECURSIVE seq (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 300
)
SELECT
    CONCAT('k6user', n, '@loadtest.local'),
    '$2a$10$91mZCrV5Tt7Nlndze9oIpuYErjr0zDWDDo/AxHFfMZJFcGtGNnwrG',
    CONCAT('k6user', n, '@loadtest.local'),
    CONCAT('k6user', n),
    'USER',
    TRUE,
    'COMMON',
    'v1',
    NOW(),
    NOW(),
    NOW()
FROM seq;

-- 발급된 id 범위 확인 (cleanup 안전용으로 기록)
SELECT MIN(id) AS min_id, MAX(id) AS max_id, COUNT(*) AS cnt
FROM tb_user
WHERE username LIKE 'k6user%@loadtest.local';
