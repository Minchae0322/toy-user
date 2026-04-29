# 이메일 인증 / 비밀번호 재설정 아키텍처

## 개요

회원가입 이메일 인증과 비밀번호 재설정을 동일한 메일 발송 인프라 위에서 동작시킨다.

- 메일 발송은 **비동기 + Spring Retry**로 응답 지연을 제거
- 발송 이력은 **`tb_email_send_history`** 테이블에 audit 용도로 적재
- 발송 횟수/쿨다운 같은 단기 상태는 **Redis**에서 관리
- 두 흐름은 Redis 키 스페이스/토큰을 **완전히 분리**해 보안 우회를 차단

---

## 컴포넌트 구성

| 컴포넌트 | 역할 |
|---|---|
| `EmailVerificationService` | 회원가입 이메일 인증 코드 발송/검증 (`email:verify:*`) |
| `PasswordResetService` | 비밀번호 재설정 인증 코드 발송/검증 + 비번 변경 (`password:reset:*`) |
| `EmailSender` | `@Async` + `@Retryable` 메일 발송, type별 제목/본문 분기, 실패 시 Redis 롤백 + history `FAILED` 처리 |
| `EmailSendHistoryService` | `tb_email_send_history` INSERT/UPDATE 전용 (각 메서드 자체 트랜잭션) |
| `AsyncConfig` | `@EnableAsync(HIGHEST_PRECEDENCE)`, `@EnableRetry`, `mailExecutor` 스레드풀 |

`@Async`/`@Retryable`은 Spring AOP 프록시 self-invocation 함정 때문에 **반드시 다른 빈에서 호출**해야 동작 — `EmailSender`를 별도 빈으로 분리한 이유.

---

## 회원가입 이메일 인증 흐름

```
POST /user/auth/email/send-code  { email }
  ↓
EmailVerificationService.sendVerificationCode
  ├─ existsByEmail (이미 가입자면 EMAIL_ALREADY_EXISTS)
  ├─ 60초 쿨다운 검증
  ├─ 1시간 5회 발송 제한 검증
  ├─ 6자리 코드 생성
  ├─ Redis 저장 (code, count++, cooldown)
  ├─ history INSERT (PENDING, type=VERIFICATION)
  └─ EmailSender.sendVerificationCodeAsync(...)  ← 즉시 응답
                  ↓ (mailExecutor 스레드)
        SMTP send (1s/2s/4s 백오프, 최대 3회)
                  ↓
         ┌────────┴────────┐
       성공                실패(@Recover)
       ├─ history SUCCESS  ├─ Redis 코드/쿨다운 삭제
       └─ 종료              ├─ 발송 카운트 -1 (시스템 책임)
                            └─ history FAILED + error_message

POST /user/auth/email/verify-code  { email, code }
  ↓
EmailVerificationService.verifyCode
  ├─ 시도 횟수 검증 (최대 5회, 초과 시 코드/시도 키 삭제 + 예외)
  ├─ 코드 일치 검증 (불일치 시 시도 카운트 +1)
  └─ 일회용 토큰 발급 (10분 TTL) → 응답

POST /user/auth/signup  { email, password, verificationToken }
  ↓ token 검증 후 가입 처리
```

---

## 비밀번호 재설정 흐름

```
POST /user/auth/password/send-code  { email }
  ↓
PasswordResetService.sendResetCode
  ├─ findByEmailAndActivated
  │    ├─ 미가입/비활성: 무음 처리 후 200 OK (이메일 enumeration 방지)
  │    └─ 가입자: 이하 진행
  ├─ 쿨다운/발송제한 검증
  ├─ Redis 저장 (code, count++, cooldown)
  ├─ history INSERT (PENDING, type=PASSWORD_RESET)
  └─ EmailSender.sendVerificationCodeAsync(... PASSWORD_RESET)

POST /user/auth/password/verify-code  { email, code }
  ↓ 검증 후 일회용 reset 토큰 반환 (10분 TTL)

POST /user/auth/password/reset  { email, token, newPassword }
  ↓
PasswordResetService.resetPassword
  ├─ 토큰 검증 (불일치/만료 시 PASSWORD_RESET_TOKEN_INVALID)
  ├─ User 조회 (없으면 USER_NOT_FOUND)
  ├─ passwordEncoder.encode(newPassword) 후 저장
  └─ 토큰 즉시 폐기 (재사용 방지)
```

---

## Redis 키 스페이스

두 흐름의 키를 분리해 카운트/쿨다운이 서로 영향을 주지 않게 했고, 토큰도 분리해 **회원가입 토큰으로 비번 재설정을 호출하는 권한 우회를 차단**했다.

| 용도 | 회원가입 | 비번 재설정 | TTL |
|---|---|---|---|
| 인증 코드 | `email:verify:code:{email}` | `password:reset:code:{email}` | 5m |
| 발송 카운트 | `email:send:count:{email}` | `password:reset:count:{email}` | 1h |
| 쿨다운 | `email:send:cooldown:{email}` | `password:reset:cooldown:{email}` | 60s |
| 시도 카운트 | `email:verify:attempt:{email}` | `password:reset:attempt:{email}` | 10m |
| 일회용 토큰 | `email:verify:token:{email}` | `password:reset:token:{email}` | 10m |

---

## 발송 정책

| 항목 | 값 | 비고 |
|---|---|---|
| 코드 자릿수 | 6 | `SecureRandom` |
| 코드 TTL | 5분 | |
| 쿨다운 | 60초 | 직전 발송 후 60초 이내 재발송 차단 |
| 발송 제한 | 1시간 5회 | 시스템 장애로 실패 시 카운트 -1 (사용자 페널티 면제) |
| 인증 시도 제한 | 5회 (10분) | 초과 시 코드/시도 키 삭제 후 차단 |
| 토큰 TTL | 10분 | 1회용, 사용 즉시 폐기 |

---

## DB 스키마: `tb_email_send_history`

| 컬럼 | 타입 | 설명 |
|---|---|---|
| id | BIGINT PK | |
| email | VARCHAR(255) | 수신자 |
| type | VARCHAR(50) | `VERIFICATION` / `PASSWORD_RESET` |
| status | VARCHAR(20) | `PENDING` / `SUCCESS` / `FAILED` |
| retry_count | INT | 최종 실패 시 시도 횟수 |
| error_message | TEXT | 실패 시 메시지 (1000자 trunc) |
| requested_at | DATETIME | 요청 시각 |
| completed_at | DATETIME | 완료/실패 시각 |

인덱스:
- `idx_email_requested (email, requested_at)` — 사용자별 발송 이력 조회
- `idx_status_requested (status, requested_at)` — 실패율/시간대별 통계

**보존 정책 미정** — 운영 중 이메일이 PII이므로 추후 보존기간(예: 90일) 정해서 익명화/삭제 배치 필요.

**저장 안 하는 것**: 인증 코드 자체 (보안). 디버깅 시엔 Redis 5분 TTL 동안 직접 조회.

---

## 비동기/재시도 메커니즘

```
@EnableAsync(order = HIGHEST_PRECEDENCE)  ← @Async가 @Retryable 바깥 프록시
@EnableRetry

@Async("mailExecutor") @Retryable(MailException.class, maxAttempts=3, backoff=1s/2s/4s)
sendVerificationCodeAsync(email, code, historyId, type)
  └─ 실패 시 → @Recover (같은 클래스, MailException 첫 인자)
```

`HIGHEST_PRECEDENCE` 지정 이유: 둘 다 `LOWEST_PRECEDENCE`면 적용 순서가 비결정적이라 `@Retryable`이 호출 스레드에서 동기 재시도되어 비동기 효과가 날아갈 수 있음.

`@Recover` 메서드는 Spring Retry가 **리플렉션으로 호출**하므로 IDE는 "unused"로 표시 — 정상.

---

## 보안 고려사항

| 위협 | 대응 |
|---|---|
| 이메일 enumeration (가입자 명단 추출) | 비번 재설정 send-code는 가입 여부 무관 200 OK |
| 회원가입 토큰을 비번 재설정에 재사용 | 토큰 prefix 분리 (`email:verify:token:` vs `password:reset:token:`) |
| 코드 brute force | 1) 시도 5회 제한, 2) 초과 시 코드/시도 키 즉시 삭제 → 신규 코드 발급 강제 |
| 발송 어뷰징 (스팸봇) | 1) 60초 쿨다운, 2) 1시간 5회 제한 |
| 토큰 재사용 | 비번 재설정 성공 시 토큰 즉시 삭제, 검증 성공한 코드/시도 키도 함께 삭제 |
| 발송 이력에 코드 노출 | history에 인증 코드 자체는 저장 안 함 |

---

## 운영/디버깅

- **메일 못 받음 신고** → `tb_email_send_history` 에서 email로 조회. `status=FAILED` + `error_message` 확인.
- **발송 실패율 모니터링** → `idx_status_requested` 인덱스로 시간대별 FAILED 카운트 쿼리.
- **SMTP 호스트 장애 시뮬레이션** → 잘못된 호스트로 임시 변경 후 `@Recover` 흐름이 정상 동작하는지 확인.

---

## 향후 개선 후보

- SMTP → SES/SendGrid HTTP API (지연 단축, 신뢰성 향상)
- Outbox 패턴 (현재 비동기 + Redis 롤백으로 충분하지만, 발송 보장이 필수가 되면 전환)
- 단기 윈도우 추가 (예: "1분 내 1회" 추가) — 현재는 60초 쿨다운으로 대체
- `EmailVerificationService` / `PasswordResetService` 공통 로직(쿨다운/카운트/시도 검증)을 별도 helper로 추출
- PII 보존 정책 + 익명화/삭제 배치
