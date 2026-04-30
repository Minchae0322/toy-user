# 사용자 알림 설정 / Kafka 연동 아키텍처

## 개요

`user-region`(본 서비스)이 알림 설정/FCM 토큰의 **source of truth**, `chat-service`가 푸시 발송 주체.
두 서비스는 Kafka 세 개 토픽으로 비동기 연동되며, REST 외부 API 로 즉시 조회 폴백도 제공한다.

- **알림 이벤트** 는 사용자에게 일이 발생할 때마다 user-region 이 발행 → chat-service 가 컨슘하여 푸시 발송
- **알림 설정** 은 사용자가 토글할 때 user-region 이 발행 → chat-service 가 자기 카피본을 upsert
- **FCM 토큰** 은 등록/갱신/삭제/소유권 이전 시 user-region 이 발행 → chat-service 가 자기 측 토큰 카피본을 upsert/제거
- 발송 시점 OFF 여부/토큰 조회는 chat-service 의 **로컬 카피본**으로 수행 (네트워크 호출 X). 카피본 미스/장애 시에만 external REST 폴백.

---

## 컴포넌트 구성

| 컴포넌트 | 역할 |
|---|---|
| `UserNotificationSetting` | 정규화 row `(userId, category, channel, enabled)` 단위 설정 저장 |
| `UserNotificationSettingService` | 조회/upsert + Spring `ApplicationEventPublisher` 로 도메인 이벤트 발행 |
| `UserNotificationSettingController` | `GET/PUT /user/{userId}/notification-settings` |
| `UserNotificationEvent` (추상) | 각 도메인이 구현하는 알림 이벤트 베이스 (`FollowCreatedNotificationEvent` 등) |
| `UserNotificationKafkaPublisher` | AFTER_COMMIT 단계에서 `user.notifications` 토픽 발행 |
| `NotificationSettingChangedEvent` | 알림 설정 변경 도메인 이벤트 |
| `NotificationSettingKafkaPublisher` | AFTER_COMMIT 단계에서 `user.notification-settings`(compacted) 토픽 발행 |
| `FcmToken` / `FcmTokenService` | 사용자 디바이스별 FCM 토큰 (UPSERT, 소유권 이전 처리) |
| `FcmTokenController` | `POST/DELETE /user/me/fcm-tokens` — 사용자 본인 토큰 등록/삭제 |
| `FcmTokenChangedEvent` | FCM 토큰 등록/갱신/삭제/소유권 이전 도메인 이벤트 |
| `FcmTokenKafkaPublisher` | AFTER_COMMIT 단계에서 `user.fcm-tokens`(compacted) 토픽 발행 |
| `UserExternalController` | `/external/users/**` — chat-service 등 내부 시스템용 사용자/토큰 조회 (internal API key 인증) |
| `KafkaProducerConfig` | 공용 `KafkaTemplate<String,Object>` Bean (idempotent producer) |

발행은 모두 `@TransactionalEventListener(AFTER_COMMIT)` — DB 트랜잭션이 커밋되어야만 외부로 발행되므로 롤백된 이벤트가 새지 않는다.

---

## 도메인 모델

### `tb_user_notification_setting`

| 컬럼 | 타입 | 설명 |
|---|---|---|
| `id` | BIGINT PK | |
| `user_id` | BIGINT | 알림 수신자 |
| `category` | ENUM | FOLLOW / COMMENT / LIKE / MENTION / CHAT / MARKETING |
| `channel` | ENUM | PUSH / EMAIL / IN_APP |
| `enabled` | BOOLEAN | OFF 일 때만 `false` |
| `created_at` / `updated_at` | DATETIME | 감사용 |

unique `(user_id, category, channel)`, idx `(user_id)`.

### default 정책: **row 가 없으면 ON**

회원가입 시 seed 하지 않는다. 사용자가 처음 OFF 로 토글할 때만 row 가 생긴다.
이 정책 덕분에 신규 카테고리/채널을 추가해도 마이그레이션이나 백필이 필요 없다.

> chat-service 측도 동일한 default ON 정책을 따라야 한다 — 카피본에 row 가 없으면 ON.

### `tb_fcm_token`

| 컬럼 | 타입 | 설명 |
|---|---|---|
| `id` | BIGINT PK | |
| `user_id` | BIGINT | 토큰 소유자 (`tb_user.id`) |
| `device_id` | VARCHAR(64) | 클라이언트가 발급/보존하는 디바이스 식별자 (UUID 등) |
| `token` | VARCHAR(512) | FCM 발급 토큰 — 갱신 가능하지만 동시점에는 유일 |
| `platform` | ENUM | `ANDROID` / `IOS` / `WEB` |
| `last_used_at` | DATETIME | 발송 성공/등록 시각, 비활성 토큰 정리 배치용 |
| `created_at` / `updated_at` | DATETIME | 감사용 |

unique `(user_id, device_id)`, unique `(token)`, idx `(user_id)`.

`(user_id, device_id)` 가 자연키. 토큰은 갱신될 수 있어도 `device_id` 는 안정적이라 row 단위 갱신을 정확하게 처리할 수 있다. `token` UNIQUE 는 한 토큰이 두 row 에 살아있지 못하게 막는 역할이며, 충돌 발생 시(계정 전환 등) `FcmTokenService` 가 자동으로 소유권을 이전한다.

---

## Kafka 토픽 스펙

### 1. `user.notifications` — 알림 이벤트 (일반 토픽)

- **producer**: user-region (`UserNotificationKafkaPublisher`)
- **consumer**: chat-service
- **key**: `recipientUserId` (String) — 같은 수신자 이벤트는 같은 파티션 → 순서 보장
- **value**: JSON (아래 페이로드)
- **권장 파티션**: 6
- **retention**: 7일

#### 페이로드 (`KafkaNotificationDto`)

```json
{
  "eventId": "uuid-v4",
  "occurredAt": "2026-04-29T10:23:45.123",
  "schemaVersion": 1,
  "eventType": "FOLLOW_CREATED",
  "category": "FOLLOW",
  "channel": "PUSH",
  "recipientUserId": 123,
  "actor": {
    "userId": 456,
    "nickname": "minchae",
    "profileImageUrl": "https://..."
  },
  "target": {
    "type": "USER",
    "id": 123
  },
  "metadata": {}
}
```

| 필드 | 설명 |
|---|---|
| `eventId` | 멱등키 — chat-service 가 중복 발송 방지용 dedup key 로 사용 |
| `eventType` | 라우팅 키 (예: `FOLLOW_CREATED`, `COMMENT_CREATED`) |
| `category` | 알림 카테고리 — chat-service 가 사용자 설정 매칭에 사용 |
| `channel` | PUSH/EMAIL/IN_APP. 채널별 설정 OFF 검사에 사용 |
| `actor` | 행위자. 시스템 알림은 null |
| `target` | 대상 객체 (`USER`/`POST`/`COMMENT`/`CHAT_ROOM` 등). 없으면 null |
| `metadata` | 이벤트별 자유 형식 (`previewText`, `commentId` 등) |

#### eventType 카탈로그 (확장 가능)

| eventType | category | actor | target | metadata 예 |
|---|---|---|---|---|
| `FOLLOW_CREATED` | FOLLOW | 팔로우 한 사람 | USER (=수신자 자기) | — |
| `COMMENT_CREATED` | COMMENT | 댓글 작성자 | POST | `commentId`, `previewText` |
| `LIKE_CREATED` | LIKE | 좋아요 누른 사람 | POST or COMMENT | — |
| `MENTION_CREATED` | MENTION | 멘션한 사람 | POST or COMMENT | `previewText` |
| `CHAT_MESSAGE_RECEIVED` | CHAT | 메시지 보낸 사람 | CHAT_ROOM | `previewText` |

### 2. `user.notification-settings` — 알림 설정 동기화 (compacted topic)

- **producer**: user-region (`NotificationSettingKafkaPublisher`)
- **consumer**: chat-service (자기 측 캐시/DB 에 upsert)
- **key**: `"{userId}:{category}:{channel}"` — 같은 조합의 최신 메시지만 보존
- **value**: JSON (아래 페이로드)
- **cleanup.policy**: `compact`

#### 페이로드 (`KafkaNotificationSettingMessage`)

```json
{
  "userId": 123,
  "category": "FOLLOW",
  "channel": "PUSH",
  "enabled": false,
  "updatedAt": "2026-04-29T10:23:45.123"
}
```

#### compacted topic 효과

- chat-service 신규 컨슈머가 붙어도 모든 사용자 최신 설정 replay 가능
- 회원가입 시 default seed 하지 않아도 됨 — chat-service 도 "key 없으면 ON" 정책

### 3. `user.fcm-tokens` — FCM 토큰 동기화 (compacted topic)

- **producer**: user-region (`FcmTokenKafkaPublisher`)
- **consumer**: chat-service (자기 측 토큰 카피본 upsert/제거)
- **key**: `"{userId}:{deviceId}"` — 같은 (사용자, 디바이스) 조합의 최신 상태만 보존
- **value**: JSON (아래 페이로드)
- **cleanup.policy**: `compact`

#### 페이로드 (`KafkaFcmTokenMessage`)

```json
{
  "userId": 123,
  "deviceId": "8f3b1f2c-...-7a",
  "token": "fGx9...",
  "platform": "ANDROID",
  "active": true,
  "updatedAt": "2026-04-29T10:23:45.123"
}
```

| 필드 | 설명 |
|---|---|
| `active` | `true` = 발송 대상, `false` = 제거/소유권 이전 등으로 더 이상 발송 X |
| `token` | 활성 시 발송에 사용. `active=false` 일 때는 마지막 알려진 값이며 발송 키로 쓰지 않음 |

#### 분기별 발행 정책 (FcmTokenService 기준)

| 분기 | 발행 |
|---|---|
| 동일 토큰 재등록 (touch) | 발행 X (값 변화 없음) |
| 같은 디바이스 토큰 갱신 | 1개 (`active=true`) |
| 위 + token UNIQUE 충돌 row 정리 | 2개 (정리된 키 `active=false` + `active=true`) |
| 토큰 소유권 이전 (다른 user 의 토큰 회수) | 2개 (옛 키 `active=false` + 새 키 `active=true`) |
| 신규 INSERT | 1개 (`active=true`) |
| unregister | 1개 (`active=false`) |

#### compacted topic 효과

- chat-service 신규 컨슈머가 붙어도 사용자별 최신 토큰 상태 replay 가능
- `active=false` 메시지는 chat-service 가 자기 카피본에서 해당 (userId, deviceId) 키를 제거(또는 비활성)하는 신호

---

## REST API

### 사용자용 (JWT 인증)

| Method | Path | Body | 응답 |
|---|---|---|---|
| `POST` | `/user/me/fcm-tokens` | `{ token, deviceId, platform }` | 200 OK (UPSERT) |
| `DELETE` | `/user/me/fcm-tokens` | `{ token }` | 200 OK (멱등) |
| `GET` / `PUT` | `/user/{userId}/notification-settings` | (설정 페이지) | `NotificationSettingResponse` |

`@CurrentUserId` 로 인증된 사용자만 자기 토큰을 조작한다. UPSERT 분기와 카프카 동기화 정책은 위 토픽 스펙 참고.

### 외부 시스템용 (`/external/**`, internal API key 인증)

`chat-service` 등 내부 시스템이 호출. `ExternalAuthenticationFilter` 가 API key 를 강제하므로 외부 인터넷에 노출되지 않도록 게이트웨이/네트워크 정책으로도 차단할 것.

| Method | Path | 응답 | 설명 |
|---|---|---|---|
| `GET` | `/external/users/{userId}` | `UserExternalDto` | 사용자 메타 (닉네임/프로필/권한 등). **토큰은 별도 엔드포인트** |
| `GET` | `/external/users?userIds=1,2,3` | `List<UserExternalDto>` | 다건 사용자 메타 |
| `GET` | `/external/users/{userId}/followings` | `List<Long>` | 팔로잉 ID 목록 |
| `GET` | `/external/users/{userId}/fcm-tokens` | `List<String>` | 토큰만 단건 — 발송 시 빠른 조회/폴백 |
| `GET` | `/external/users/fcm-tokens?userIds=1,2,3` | `List<UserFcmTokensExternalDto>` (`{userId, tokens}`) | 토큰만 다건. 토큰 0개 사용자는 응답에서 제외 |

> **책임 분리 정책**: 사용자 메타(`UserExternalDto`) 와 발송용 토큰은 도메인이 다르므로 응답을 섞지 않는다.
> 발송 측은 거의 항상 토큰만 필요하고, 사용자 메타가 필요한 알림 페이로드는 이미 Kafka `KafkaNotificationDto.actor` 에 포함되어 있다.

#### chat-service 측 사용 패턴

1. **평소** — Kafka 카피본만 사용. 외부 호출 0회.
2. **카피본 미스 시 (replay 진행 중, 신규 사용자 등)** — `/external/users/{userId}/fcm-tokens` 단건 폴백 후 자기 카피본 채움.
3. **운영 디버깅** — `/external/users/fcm-tokens?userIds=...` 다건으로 즉시 확인.

---

## 흐름

### 알림 이벤트 발행 (예: 팔로우)

```
toggleFollow (UserService)
  ├─ Follow 저장
  ├─ ApplicationEventPublisher.publishEvent(FollowCreatedNotificationEvent)
  └─ @Transactional commit
              ↓
  UserNotificationKafkaPublisher  @TransactionalEventListener(AFTER_COMMIT)
              ↓
  KafkaTemplate.send("user.notifications", recipientUserId, payload)
              ↓
        chat-service consumer
              ├─ 자기 카피본에서 (recipientUserId, category, channel) 조회
              ├─ enabled=false → 차단
              └─ 발송
```

### 알림 설정 변경

```
PUT /user/{userId}/notification-settings   { category, channel, enabled }
              ↓
UserNotificationSettingService.updateOne
  ├─ upsert(UserNotificationSetting)
  ├─ ApplicationEventPublisher.publishEvent(NotificationSettingChangedEvent)
  └─ @Transactional commit
              ↓
NotificationSettingKafkaPublisher  @TransactionalEventListener(AFTER_COMMIT)
              ↓
KafkaTemplate.send("user.notification-settings", "{userId}:{cat}:{ch}", payload)
              ↓
chat-service consumer → 로컬 카피본 upsert
```

### FCM 토큰 등록/삭제

```
POST   /user/me/fcm-tokens   { token, deviceId, platform }
DELETE /user/me/fcm-tokens   { token }
              ↓
FcmTokenService.register / unregister
  ├─ tb_fcm_token UPSERT or DELETE  (분기별 처리)
  ├─ ApplicationEventPublisher.publishEvent(FcmTokenChangedEvent)  (필요한 만큼 1~2개)
  └─ @Transactional commit
              ↓
FcmTokenKafkaPublisher  @TransactionalEventListener(AFTER_COMMIT)
              ↓
KafkaTemplate.send("user.fcm-tokens", "{userId}:{deviceId}", payload)
              ↓
chat-service consumer → 로컬 토큰 카피본 upsert (active=true) 또는 제거 (active=false)
```

---

## 새 알림 유형 추가하는 법 (개발자 가이드)

예: 댓글 알림 추가.

1. **`NotificationCategory`** 에 enum 추가 (이미 정의되어 있으면 skip)
2. **`UserNotificationEvent` 구현체** 작성
   ```java
   public class CommentCreatedNotificationEvent extends UserNotificationEvent {
       @Override public Long recipientUserId() { return postOwnerId; }
       @Override public String toEventType() { return "COMMENT_CREATED"; }
       @Override public NotificationCategory category() { return NotificationCategory.COMMENT; }
       @Override public NotificationActor actor() { return new NotificationActor(...); }
       @Override public NotificationTarget target() { return new NotificationTarget("POST", postId); }
       @Override public Map<String, Object> metadata() {
           return Map.of("commentId", commentId, "previewText", preview);
       }
   }
   ```
3. **도메인 서비스에서 발행**
   ```java
   eventPublisher.publishEvent(new CommentCreatedNotificationEvent(...));
   ```

→ DB 마이그레이션이나 publisher 수정 없이 새 알림 유형 추가 완료.
chat-service 측에서도 `eventType` 분기만 추가하면 끝.

---

## 신뢰성/주의사항

- **AFTER_COMMIT 이후 Kafka 실패** 시 메시지 유실 가능. 현재는 로그만 찍음 → 운영 단계에서 **Outbox 패턴** 도입 검토.
- **idempotent producer + acks=all** 로 producer 측 중복/유실 방지. consumer 측 dedup 은 `eventId` 기반.
- **순서 보장**: 알림 이벤트는 `recipientUserId` partitioning 으로 사용자별 순서 보장. 설정 동기화는 compacted 라 최종 상태만 의미가 있음.
- **profileImageUrl 조회 비용**: follow 발행 시 actor 의 primary 프로필 URL 을 조회 (lazy-loading + 1쿼리). 알림 양 늘면 user 캐시 도입 고려.

---

## 환경 변수

| 변수 | 기본값 | 설명 |
|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka 브로커 |
| `KAFKA_PRODUCER_ACKS` | `all` | producer acks |
| `KAFKA_PRODUCER_RETRIES` | `3` | producer retries |
| `KAFKA_PRODUCER_IDEMPOTENCE` | `true` | exactly-once 발행 |
| `KAFKA_NOTIFICATION_EVENTS_TOPIC` | `user.notifications` | 알림 이벤트 토픽 |
| `KAFKA_NOTIFICATION_SETTINGS_TOPIC` | `user.notification-settings` | 설정 동기화 토픽 |
| `KAFKA_NOTIFICATION_FCM_TOKENS_TOPIC` | `user.fcm-tokens` | FCM 토큰 동기화 토픽 (compacted) |

---

## chat-service 측 연동 체크리스트

- [ ] `KafkaNotificationDto` 정의 — 위 페이로드 필드와 호환 (필드명 일치, `USE_TYPE_INFO_HEADERS=false` 라 클래스 풀패스 무관)
- [ ] `user.notification-settings` consumer 추가 — 컨슈머 그룹 분리, 자기 DB/캐시 upsert
- [ ] settings 토픽 `NewTopic` Bean 에 `cleanup.policy=compact` 설정
- [ ] eventType 라우팅 분기 (FOLLOW_CREATED → 푸시 메시지 본문 생성)
- [ ] `eventId` 기반 dedup (Redis SET 등으로 짧은 TTL)
- [ ] 발송 직전 카피본에서 `(recipientUserId, category, channel)` 조회 → enabled=false 면 skip
- [ ] `user.fcm-tokens` consumer 추가 — `cleanup.policy=compact`, 자기 측 토큰 카피본에 `(userId, deviceId)` 단위 upsert. `active=false` 메시지 받으면 해당 키 제거 (또는 비활성)
- [ ] FCM 발송 시 `(recipientUserId)` 의 `active=true` 토큰들을 모아 `MulticastMessage` 로 일괄 발송
- [ ] 카피본 미스 시 `/external/users/{userId}/fcm-tokens` 단건 폴백 호출 후 캐시 보충 (재기동 직후 등)
