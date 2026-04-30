# `KafkaTopicConfig` 한 줄씩 설명

`src/main/java/com/example/toyauth/app/config/KafkaTopicConfig.java` 의 모든 결정 이유 정리.
나중에 누가 이 파일을 보고 "왜 이렇게 짰지?" 라고 물을 때 답이 되는 문서.

---

## 1. 클래스가 하는 일 (한 문장)

부팅 시 Kafka 브로커에 세 개 토픽(`user.notifications`, `user.notification-settings`, `user.fcm-tokens`)을
**없으면 만들고 있으면 그대로 두는** declarative 선언.

---

## 2. import 별 역할

```java
import org.apache.kafka.clients.admin.NewTopic;       // 토픽 spec 을 표현하는 Kafka API 객체
import org.apache.kafka.common.config.TopicConfig;    // "cleanup.policy", "retention.ms" 같은 config key 상수
import org.springframework.kafka.config.TopicBuilder; // NewTopic 을 깔끔하게 만들어주는 Spring 빌더
```

- `NewTopic` 자체는 Kafka 가 정의한 객체 — 그냥 손으로도 만들 수 있지만 (`new NewTopic(name, partitions, replicas)`)
  config map 까지 같이 넘기려면 코드가 지저분해짐
- `TopicBuilder` 가 `NewTopic` 을 fluent style 로 감싼 Spring 의 sugar
- `TopicConfig` 의 상수를 쓰는 이유: 문자열 오타 방지 (`"cleanp.policy"` 같은 실수 컴파일 타임에 안 잡힘)

---

## 3. `@Configuration` 의 의미

```java
@Configuration
public class KafkaTopicConfig { ... }
```

이 클래스 안의 `@Bean` 메서드들이 Spring 컨테이너에 등록됨. 그러면 자동으로 등록되는
`KafkaAdmin` Bean (Spring Boot Kafka starter 가 자동 구성) 이 부팅 시 컨테이너에서 모든
`NewTopic` Bean 을 찾아서 브로커에 ensure 함.

**핵심 — 우리가 직접 `AdminClient.createTopics()` 를 호출하지 않는다**. Bean 으로 선언만 하면
Spring Boot 가 알아서 처리.

---

## 4. 필드 — `@Value` 로 외부 주입

```java
@Value("${app.kafka.notification.events-topic}")
private String eventsTopic;

@Value("${app.kafka.notification.settings-topic}")
private String settingsTopic;

@Value("${app.kafka.notification.fcm-tokens-topic}")
private String fcmTokensTopic;
```

토픽 이름을 코드에 하드코딩하지 않고 `application.yml` → 환경변수에서 주입.

**왜 이렇게**:
- `Publisher` 들도 같은 변수를 `@Value` 로 받고 있어서 publisher 와 토픽 생성이 **반드시 같은 이름**
  을 보게 됨. 한쪽만 바뀌면 컴파일은 통과하는데 publish 한 토픽이 자동 생성 안 되는 상황 방지
- 환경별 prefix 도입 가능 (`dev.user.fcm-tokens` 같은). prod 와 dev 가 같은 클러스터를 공유할 때
  격리하는 흔한 패턴

```java
@Value("${app.kafka.replication-factor:1}")
private short replicationFactor;
```

**`short` 인 이유**: Kafka 의 `NewTopic(String, int, short)` 시그니처가 replication factor 를 `short`
로 받음. 역사적 이유라 어쩔 수 없음. `int` 로 받으면 `TopicBuilder.replicas()` 에 넘길 때 캐스팅 필요.

**디폴트 1 인 이유**: 로컬/개발은 단일 브로커. replica 2 이상 요구하면 부팅 시 `InvalidReplicationFactorException`
으로 터짐. prod 에선 환경변수로 3 주입.

---

## 5. `notificationsTopic()` — 알림 이벤트 토픽

```java
@Bean
public NewTopic notificationsTopic() {
    return TopicBuilder.name(eventsTopic)
        .partitions(3)
        .replicas(replicationFactor)
        .config(TopicConfig.RETENTION_MS_CONFIG,
            String.valueOf(Duration.ofDays(7).toMillis()))
        .build();
}
```

### `partitions(3)`

- key 가 `recipientUserId` → 같은 수신자 이벤트는 같은 파티션 → 사용자별 순서 보장
- 3 의 이유: 토이 단계엔 컨슈머 1~3개로 충분, 다른 두 토픽과 통일성. 트래픽 늘면 그때 alter 로 늘리면 됨
  (compacted 토픽과 달리 일반 토픽은 partition 늘려도 정합성 안 깨짐 — key 분포만 살짝 재배치)

### `replicas(replicationFactor)`

위에서 환경변수로 주입받은 값. local=1, prod=3.

### `RETENTION_MS_CONFIG` = 7일

- 알림 이벤트는 시의성 있는 데이터 — 7일 지나면 발송할 의미 없음
- compacted 가 **아닌** 일반 토픽이므로 retention 만료 시 삭제됨
- `Duration.ofDays(7).toMillis()` 로 적은 이유: `604800000` 같은 raw 숫자 박으면 가독성 X.
  `String.valueOf(...)` 가 필요한 건 Kafka config map 이 모든 값을 String 으로 받기 때문

---

## 6. `notificationSettingsTopic()` — 알림 설정 (compacted)

```java
@Bean
public NewTopic notificationSettingsTopic() {
    return TopicBuilder.name(settingsTopic)
        .partitions(3)
        .replicas(replicationFactor)
        .compact()
        .config(TopicConfig.DELETE_RETENTION_MS_CONFIG,
            String.valueOf(Duration.ofDays(7).toMillis()))
        .build();
}
```

### `partitions(3)` — 알림 토픽보다 작은 이유

- 사용자가 알림 설정을 토글하는 frequency 는 알림 발생 frequency 보다 훨씬 낮음 → throughput 여유 불필요
- **compacted 토픽은 partition 수를 나중에 늘리는 게 위험하다**. partition 수가 바뀌면 hash 가 달라져서
  같은 key 가 다른 파티션에 떨어짐 → compaction 정합성 깨짐 (같은 key 가 두 파티션에 동시 존재).
  처음에 보수적으로 잡고 변경 X

### `.compact()`

`config("cleanup.policy", "compact")` 의 sugar. 이게 핵심:

- 일반 토픽: retention 시간 지나면 삭제
- compacted 토픽: **같은 key 의 최신 메시지만 유지**, 옛날 메시지는 압축으로 사라짐
- 효과: chat-service 신규 컨슈머가 토픽을 처음부터 읽어도 모든 사용자의 **현재 설정 상태**가 복원됨
- "회원가입 시 default seed 안 해도 됨 (key 없으면 ON 정책)" 이 가능한 이유

### `DELETE_RETENTION_MS_CONFIG` = 7일

이게 약간 헷갈리는 설정인데, **compacted 토픽에서 tombstone 을 얼마나 보존할지** 의미.

- tombstone = `value=null` 인 메시지. compacted 토픽에서 "이 key 를 지워라" 는 신호
- 디폴트는 **24시간** — 짧음
- 만약 chat-service 가 25시간 다운돼있으면? tombstone 이 이미 사라져서 "삭제 신호" 를 못 받음 →
  자기 카피본에 stale row 가 남게 됨
- 7일로 늘리면 운영 사고로 컨슈머 며칠 다운돼도 안전

지금 도메인에선 명시적 tombstone 은 안 쓰지만(설정은 항상 enabled true/false 로 보냄, null 안 보냄)
미래 안전판으로 둠.

---

## 7. `fcmTokensTopic()` — FCM 토큰 (compacted)

```java
@Bean
public NewTopic fcmTokensTopic() {
    return TopicBuilder.name(fcmTokensTopic)
        .partitions(3)
        .replicas(replicationFactor)
        .compact()
        .config(TopicConfig.DELETE_RETENTION_MS_CONFIG,
            String.valueOf(Duration.ofDays(7).toMillis()))
        .build();
}
```

기본 구조는 settings 토픽과 동일. 차이점은 운영 의미:

### 여기서 `delete.retention.ms` 가 더 중요한 이유

FCM 토큰 도메인은 **`active=false` 메시지** 를 사실상 tombstone 처럼 씀 — 토큰 unregister, 디바이스
회수, 소유권 이전 시 chat-service 에게 "이 (userId, deviceId) 토큰 더 이상 발송하지 마" 라고 알리는 신호.

- 만약 이 메시지가 사라지면 chat-service 가 비활성 토큰으로 계속 푸시 시도 → FCM 의 `NotRegistered`
  에러 / 사용자가 다른 사람 알림 받는 사고
- 7일 보존 = 컨슈머가 며칠 다운돼도 안전하게 받을 수 있음

---

## 8. `NewTopic` 이 못 하는 것 (한계)

`KafkaAdmin` 은 Bean 을 보고 토픽을 ensure 하는데, **"없을 때만 생성"** 만 함.

| 시나리오 | `NewTopic` 으로 처리 가능? |
|---|---|
| 토픽 신규 생성 | ✅ |
| 이미 있는 토픽의 partition 수 변경 | ❌ |
| 이미 있는 토픽의 cleanup.policy 변경 | ❌ |
| 이미 있는 토픽의 retention 변경 | ❌ |
| 토픽 삭제 | ❌ |

운영에서 spec 변경하려면:

```bash
# partition 늘리기 (줄이는 건 불가능)
kafka-topics.sh --bootstrap-server ... --alter --topic user.notifications --partitions 12

# config 변경
kafka-configs.sh --bootstrap-server ... --alter --entity-type topics \
  --entity-name user.fcm-tokens --add-config delete.retention.ms=1209600000
```

또는 Terraform 의 `kafka_topic` 리소스로 alter (drift detection 까지 됨).

**즉, 코드에서 `partitions(6)` → `partitions(12)` 로 바꾸고 배포해도 기존 토픽은 그대로**. 새 환경에서만
12로 만들어짐. 이게 함정.

---

## 9. 왜 다른 패턴이 아닌가 — 짧은 비교

### 자동 생성 (`auto.create.topics.enable=true`) 안 쓰는 이유

- producer 가 첫 publish 할 때 브로커가 토픽 자동 생성 가능
- **단점**: 디폴트 partition / replication 으로 만들어짐 → cleanup.policy 같은 도메인 spec 무시
- compacted 토픽이 일반 토픽으로 만들어지면 6개월 뒤 retention 만료로 데이터 사라짐

### `AdminClient.createTopics()` 직접 호출 안 쓰는 이유

- 부팅 hook 에서 명령형으로 호출 가능하지만
- Spring 의 `KafkaAdmin` 이 idempotent + 에러 핸들링 + 부팅 타이밍 다 처리함 → 다시 짤 이유 없음

### Terraform 안 쓰는 이유 (지금은)

- 토이 단계, 운영팀 분리 안 됨, 환경 단순함 → 까는 비용 > 가치
- 두 번째 producer 서비스 등장하거나 운영팀이 토픽 직접 만지기 시작하면 그 시점에 옮기는 PR

---

## 10. 환경변수 정리

| 변수 | 디폴트 | 설명 |
|---|---|---|
| `KAFKA_NOTIFICATION_EVENTS_TOPIC` | `user.notifications` | 알림 이벤트 토픽명 |
| `KAFKA_NOTIFICATION_SETTINGS_TOPIC` | `user.notification-settings` | 설정 동기화 토픽명 |
| `KAFKA_NOTIFICATION_FCM_TOKENS_TOPIC` | `user.fcm-tokens` | FCM 토큰 동기화 토픽명 |
| `KAFKA_REPLICATION_FACTOR` | `1` | replica 수. 운영은 3 |

---

## 11. 한 줄 요약

> 알림 도메인의 토픽 spec(이름 / partition / cleanup.policy / retention)을 user-region 한 곳에
> 모은 카탈로그. 부팅 시 Spring 의 `KafkaAdmin` 이 보고 브로커에 ensure 함. 한계는 "없을 때만 생성"
> 이라 운영에서 spec 바꾸려면 `kafka-configs.sh` 또는 Terraform 으로 직접.
