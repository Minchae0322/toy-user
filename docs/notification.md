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
| `KafkaTopicConfig` | 세 토픽 `NewTopic` Bean — partition / cleanup.policy / retention 의 SoT |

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

### 토픽 관리 (ownership / 생성)

토픽 spec(파티션 / cleanup.policy / retention)의 **source of truth 는 user-region 의 `KafkaTopicConfig`**.
`KafkaAdmin` 이 부팅 시 idempotent 하게 ensure 한다 — 없으면 생성, 있으면 그대로.

**왜 user-region 이 owner 인가**

- user-region 이 데이터의 producer 이자 알림 도메인의 owner
- compacted 토픽 두 개의 spec(특히 `cleanup.policy=compact`) 이 어긋나면 chat-service 의 카피본
  replay 보장이 깨짐 → consumer 쪽에서 만들면 drift 위험이 커짐
- 양쪽이 동시에 `NewTopic` 선언해도 idempotent 라 충돌은 안 나지만, 같은 spec 을 두 곳에 손으로
  유지해야 하므로 SoT 를 한 곳으로 고정

**chat-service 는**

- 토픽 생성/관리 코드를 두지 않는다 (컨슈머만 붙임)
- 토픽이 아직 없는 상태로 컨슈머가 먼저 떠도 빈 구독으로 대기 → user-region 부팅 시 ensure 후 정상 동작

**`NewTopic` 의 한계 — 알아둬야 할 점**

- **"없을 때만 생성"**. 이미 만들어진 토픽의 partition 수나 config 는 변경하지 않음
- 운영에서 spec 변경(파티션 늘리기, retention 조정 등)은 `kafka-topics.sh --alter` 또는 Terraform 으로
  직접. 코드 수정만으로는 반영되지 않음
- compacted 토픽의 partition 수 변경은 특히 위험 — 같은 key 가 다른 파티션에 떨어지면 compaction
  정합성이 깨짐 → 처음에 충분히 잡고 변경하지 않는 전제로 설계
- 실서비스 가면 `NewTopic` Bean 보다 **Terraform/IaC** 로 분리하는 게 정석 (앱 배포와 토픽 변경 분리,
  drift detection, 권한 분리). 토이 단계는 `NewTopic` 으로 충분

**환경별 replication factor**

| 환경 | 값 | 비고 |
|---|---|---|
| local / dev | 1 | 단일 브로커 |
| prod | 3 | 표준 |

`KAFKA_REPLICATION_FACTOR` 환경변수로 제어 (디폴트 1).

---

### 1. `user.notifications` — 알림 이벤트 (일반 토픽)

> **단일 토픽 정책** — 팔로우/댓글/좋아요/멘션/채팅 등 **모든 알림 도메인이 이 한 토픽을 공유**한다.
> 도메인별 토픽 분리(`user.follow-notifications` 같은 것)는 두지 않으며, 분기는 페이로드의 `eventType` 으로 한다.
> 이유: (1) 수신자별 순서가 토픽 단위로 묶여야 같은 사용자에게 도착하는 알림 순서가 깨지지 않음, (2) chat-service 의 컨슈머/dedup/카피본 로직을 도메인마다 복제할 필요 없음, (3) 새 알림 도메인 추가 시 토픽 신설/배포 절차가 불필요.

- **producer**: user-region (`UserNotificationKafkaPublisher`), content-service (`KafkaNotificationProducer`)
- **consumer**: chat-service (`UserNotificationConsumer`)
- **key**: `userId` (String) — 같은 수신자 이벤트는 같은 파티션 → 순서 보장
- **value**: JSON (아래 페이로드)
- **partitions**: 3
- **retention**: 7일

#### 페이로드 (`KafkaNotificationDto`)

페이로드 스키마는 chat-service / content-service 와 **필드명/타입까지 동일**. 세 서비스 중 한쪽만 바뀌면 깨짐.

```json
{
  "userId": 123,
  "type": "FOLLOW",
  "title": "새 팔로우",
  "content": "민채님이 회원님을 팔로우했습니다.",
  "referenceId": "456",
  "referenceType": "USER",
  "actionUrl": "/user/456/feeds",
  "channels": ["IN_APP"],
  "actorId": 456,
  "actorNickname": "민채",
  "actorProfileImageUrl": null
}
```

| 필드 | 설명 |
|---|---|
| `userId` | 알림 수신자 — Kafka 메시지 key 와 동일 |
| `type` | `NotificationType` enum (FEED_COMMENT, FOLLOW, BATTLE_INVITE, ...). chat-service 가 라우팅 / 사용자 설정 매칭에 사용 |
| `title` / `content` | **producer 가 미리 조립한 푸시 본문**. 다국어/문구 변경은 producer 만 재배포 |
| `referenceId` / `referenceType` | 알림이 가리키는 대상 객체. `referenceType` ∈ FEED / BATTLE / BATTLE_ITEM / CHAT_ROOM / USER / SYSTEM |
| `actionUrl` | 클릭 시 이동 경로 (예: `/user/456/feeds`, `/feed/123`) |
| `channels` | `IN_APP / WEBSOCKET / PUSH` 중 일부. consumer 가 채널별 발송 분기 |
| `actor*` | 행위자 정보. 시스템 알림은 null |

#### type 카탈로그 — `NotificationType` enum

| type | title | 발행 서비스 | referenceType | 기본 채널 |
|---|---|---|---|---|
| `FEED_COMMENT` | 새 댓글 | content-service | FEED | IN_APP, PUSH |
| `BATTLE_ITEM_COMMENT` | 새 댓글 | content-service | BATTLE_ITEM | IN_APP, PUSH |
| `FEED_LIKE` | 좋아요 | content-service | FEED | IN_APP |
| `BATTLE_ITEM_LIKE` | 좋아요 | content-service | BATTLE_ITEM | IN_APP |
| `FOLLOW` | 새 팔로우 | **user-region** | USER | IN_APP |
| `CHAT` | 새 메시지 | chat-service (자가 발행) | CHAT_ROOM | IN_APP, PUSH |
| `BATTLE_INVITE` | 배틀 초대 | content-service | BATTLE | IN_APP, PUSH |
| `BATTLE_RESULT` | 배틀 결과 | content-service | BATTLE | IN_APP, PUSH |
| `SYSTEM` | 시스템 알림 | (any) | SYSTEM | IN_APP |

### 2. `user.notification-settings` — 알림 설정 동기화 (compacted topic)

- **producer**: user-region (`NotificationSettingKafkaPublisher`)
- **consumer**: chat-service (자기 측 캐시/DB 에 upsert)
- **key**: `"{userId}:{category}:{channel}"` — 같은 조합의 최신 메시지만 보존
- **value**: JSON (아래 페이로드)
- **partitions**: 3
- **cleanup.policy**: `compact`
- **delete.retention.ms**: 7일 — tombstone(삭제 신호) 보존. 디폴트 24h 는 컨슈머 다운이 그 이상이면 위험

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
- **partitions**: 3
- **cleanup.policy**: `compact`
- **delete.retention.ms**: 7일 — `active=false` tombstone 메시지 보존. chat-service 다운 동안에도 안전하게 받도록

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
| `GET` | `/external/users/{userId}/notification-settings` | `NotificationSettingsExternalDto` | 사용자 알림 설정 카피본 폴백 (TTL 만료/미스 시) |
| `POST` | `/external/users/notification-settings/batch` | body: `{userIds:[...]}` (max 1000) → `List<NotificationSettingsExternalDto>` | 다건 알림 설정 조회. OFF 가 없는 사용자도 `settings:[]` 로 포함. URL 길이/IN 절 한계 회피용 POST |

> **책임 분리 정책**: 사용자 메타(`UserExternalDto`) 와 발송용 토큰은 도메인이 다르므로 응답을 섞지 않는다.
> 발송 측은 거의 항상 토큰만 필요하고, 사용자 메타가 필요한 알림 페이로드는 이미 Kafka `KafkaNotificationDto.actor` 에 포함되어 있다.

#### chat-service 측 사용 패턴

1. **평소** — Kafka 카피본만 사용. 외부 호출 0회.
2. **FCM 토큰 카피본 미스 시 (replay 진행 중, 신규 사용자 등)** — `/external/users/{userId}/fcm-tokens` 단건 폴백 후 자기 카피본 채움.
3. **알림 설정 카피본 TTL 만료 / 미스 시 (단건)** — `/external/users/{userId}/notification-settings` 단건 폴백 후 자기 캐시 갱신.
4. **알림 설정 카피본 TTL batch refresh (다건)** — `POST /external/users/notification-settings/batch` 로 1000건 단위 chunk. 응답에 모든 요청 userId 가 포함되므로 (settings 비어있을 수 있음) "응답 누락 = 호출 실패", "settings:[] = 모두 ON" 으로 명확 구분.
5. **운영 디버깅** — `/external/users/fcm-tokens?userIds=...` 다건으로 즉시 확인.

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
  KafkaTemplate.send("user.notifications", userId, payload)
              ↓
        chat-service consumer
              ├─ payload.channels 별로 발송 분기 (IN_APP / WEBSOCKET / PUSH)
              ├─ payload.title / content / actionUrl 그대로 사용 (producer 가 조립함)
              └─ 사용자 알림 OFF 면 차단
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

> **왜 `UserNotificationEvent` 와 `KafkaNotificationDto` 를 분리해 두나** (이중 DTO 설계 의도)
> - **AFTER_COMMIT 보장만 필요하다면** `eventPublisher.publishEvent(KafkaNotificationDto)` 한 단계로도 충분 — content-service 처럼 빌더 직호출 패턴.
> - 그럼에도 user-region 은 도메인 이벤트(`FollowCreatedNotificationEvent` 등) 를 사이에 두는 이유:
>   - **매핑 캡슐화**: `Follow` → 페이로드 변환 로직이 도메인 이벤트 클래스 안에 갇힌다. `Follow` 필드 변경의 영향 범위가 서비스 코드까지 번지지 않는다.
>   - **서비스 코드 비대화 방지**: 알림 타입이 늘수록 서비스에서 빌더 호출이 길어지는 걸 막는다.
>   - **추가 listener 여지**: 같은 도메인 이벤트에 메트릭/감사 로그/외부 webhook 등 별도 `@EventListener` 를 붙일 수 있다 (Kafka publisher 와 독립).
> - 알림 타입이 1~2개로 끝나는 도메인이라면 굳이 도메인 이벤트 클래스를 두지 않고 DTO 직발행도 OK.

예: 멘션 알림 추가.

1. **`NotificationType`** 에 enum 값 추가 — title 과 content 템플릿까지 함께 정의.
   chat-service / content-service 의 enum 도 같은 값을 가져야 한다.
   ```java
   MENTION("새 멘션", "%s님이 회원님을 멘션했습니다.")
   ```
2. **`UserNotificationEvent` 구현체** 작성 — 생성자는 `private` 으로 막고 정적 팩토리 `from(...)` 만 노출.
   엔티티 → 이벤트 매핑을 호출자가 아닌 이벤트 클래스 안에 가둬서 도메인 필드 변경 영향 범위를 좁힌다 (`FollowCreatedNotificationEvent` 참고).
   ```java
   @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
   public class MentionCreatedNotificationEvent extends UserNotificationEvent {
       private final Long mentionedUserId;
       private final Long mentionerUserId;
       private final String mentionerNickname;
       private final String mentionerProfileImageUrl;
       private final Long postId;

       public static MentionCreatedNotificationEvent from(Mention mention, String mentionerProfileImageUrl) {
           // ...
       }

       @Override
       public KafkaNotificationDto toKafkaDto() {
           NotificationType type = NotificationType.MENTION;
           return KafkaNotificationDto.builder()
               .userId(mentionedUserId)
               .type(type)
               .title(type.getTitle())
               .content(type.formatContent(mentionerNickname))
               .referenceId(String.valueOf(postId))
               .referenceType(NotificationReferenceType.FEED)
               .actionUrl("/feed/" + postId)
               .channels(List.of(NotificationChannel.IN_APP, NotificationChannel.PUSH))
               .actorId(mentionerUserId)
               .actorNickname(mentionerNickname)
               .actorProfileImageUrl(mentionerProfileImageUrl)
               .build();
       }
   }
   ```
3. **도메인 서비스에서 발행** — 정적 팩토리로만 호출 (생성자는 private).
   ```java
   eventPublisher.publishEvent(MentionCreatedNotificationEvent.from(mention, profileUrl));
   ```

→ user-region 측 publisher 코드 수정 없이 새 알림 유형 추가 완료.
chat-service 는 `NotificationType` enum 만 동일하게 늘리면 자동으로 처리됨 (본문은 producer 가 이미 조립).

---

## 신뢰성/주의사항

- **AFTER_COMMIT 이후 Kafka 실패** 시 메시지 유실 가능. 현재는 로그만 찍음 → 운영 단계에서 **Outbox 패턴** 도입 검토.
- **idempotent producer + acks=all** 로 producer 측 중복/유실 방지. 페이로드에는 별도 dedup key 가 없으므로 chat-service 가 같은 알림을 두 번 받을 위험은 (a) producer 재시도 (b) 컨슈머 재처리 양쪽에 노출. 필요해지면 `eventId` 필드 추가 + chat-service Redis SET dedup 도입.
- **순서 보장**: 같은 `userId` 기준 partition 일관 → 사용자별 순서 보장.
- **`actorProfileImageUrl` 정책**: FOLLOW 알림은 `null` 로 보낸다. 클라이언트가 알림 리스트에서 actor 아바타가 필요하면 `actorId` 로 user API 를 호출. 발행 시점 N+1 쿼리(첨부파일 조회)도 회피. 다른 알림 타입은 producer 가 이미 캐시된 값(actor 컨텍스트)이 있을 때만 채운다.
- **multi-producer 호환성**: 같은 토픽에 user-region 과 content-service 가 동시에 producer. `NotificationType` / `NotificationChannel` / `NotificationReferenceType` 세 enum 값이 양쪽 코드와 일치해야 한다. 한쪽만 enum 값 추가/삭제 하면 컨슈머가 역직렬화 실패하므로 **enum 변경은 항상 chat-service 와 producer 양쪽을 동시에 PR**.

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
| `KAFKA_REPLICATION_FACTOR` | `1` | `NewTopic` 생성 시 replica 수. 운영은 `3` 권장 |

---

## chat-service 측 연동 체크리스트

> **토픽 spec 은 user-region 의 `KafkaTopicConfig` 가 SoT.** chat-service 는 토픽을 생성하지 말고
> 컨슈머만 붙인다. 토픽이 아직 없으면 user-region 부팅 시 `KafkaAdmin` 이 ensure 하므로 빈 구독
> 상태로 잠시 대기하면 됨.

- [x] `KafkaNotificationDto` 정의 — content-service / user-region 과 동일 필드 (✅ 현재 일치)
- [x] `user.notifications` consumer (`UserNotificationConsumer`) — channel 별 발송 분기
- [ ] `NotificationType` enum 추가 시 user-region / content-service / chat-service 세 곳 동시 배포
- [ ] `NotificationChannel` 변경 시 user-region 의 `tb_user_notification_setting.channel` 마이그레이션 동시 처리
- [ ] (선택) `user.notification-settings` consumer 추가 — 사용자별 OFF 캐시. 현재는 chat-service 가 Redis 기반 단순 룸 토글만 사용
- [ ] (선택) `user.fcm-tokens` consumer 추가 — 자기 측 토큰 카피본에 `(userId, deviceId)` 단위 upsert
- [ ] (선택) `eventId` 필드 도입 + Redis SET dedup — 현재 페이로드엔 없음. 멀티 발송 위험이 보이면 추가
