# Kafka 발행 신뢰성 패턴 — `@TransactionalEventListener(AFTER_COMMIT)`

이 프로젝트의 모든 Kafka publisher (`UserNotificationKafkaPublisher`, `NotificationSettingKafkaPublisher`,
`FcmTokenKafkaPublisher`) 가 같은 패턴을 따른다. **왜 이 패턴인가** 와 **어디까지 보장하는가** 를 정리.

---

## 1. 풀려는 문제 — DB ↔ Kafka 원자성

```
@Transactional
public void register(...) {
    fcmTokenRepository.save(token);   // DB 작업
    kafkaTemplate.send(...);          // Kafka 작업
}
```

DB 와 Kafka 는 **서로 다른 시스템**이라 두 작업의 원자성(둘 다 성공 or 둘 다 실패) 을
하나의 트랜잭션으로 묶을 수 없다. try/catch 로도 풀리지 않는 분산 시스템 본질 문제.

깨지는 시나리오:

1. DB save 성공 → Kafka send 실패 → DB 만 반영, chat-service 모름
2. DB save 성공 → Kafka send 성공 → 이후 코드에서 예외 → DB 롤백 → **Kafka 메시지는 이미 나감**

특히 시나리오 2 가 치명적. chat-service 는 "토큰 등록됨" 이라 인지하고 발송 시도 → 실제론 토큰
없음 → FCM 에러 / 다른 사용자에게 알림 가는 사고.

---

## 2. 세 가지 옵션 비교

### A. 트랜잭션 내 직접 `send()` + `try/catch`

```java
@Transactional
public void register(...) {
    fcmTokenRepository.save(token);
    try {
        kafkaTemplate.send(...).get();   // 또는 fire-and-forget
    } catch (Exception e) { log.error(...); }
    someOtherStep();   // 여기서 예외 → 트랜잭션 롤백
}
```

- ❌ **시나리오 2 못 막음** — send 가 성공한 게 문제라 catch 로 풀 수 없음
- ❌ `.get()` 으로 동기 대기하면 트랜잭션 시간 길어짐 → DB connection pool 점유 → 다른 요청 영향
- ❌ 도메인 로직(`register`)이 인프라(Kafka)를 알아야 함 — 책임 섞임

### B. `@TransactionalEventListener(AFTER_COMMIT)` — **이 프로젝트 채택**

```java
@Transactional
public void register(...) {
    fcmTokenRepository.save(token);
    eventPublisher.publishEvent(FcmTokenChangedEvent.activated(...));
    // publishEvent 는 즉시 실행 X — 트랜잭션 동기화 매니저에 큐잉
}
        ↓ commit 성공
@TransactionalEventListener(phase = AFTER_COMMIT)
public void onFcmTokenChanged(FcmTokenChangedEvent event) {
    kafkaTemplate.send(...);
}
```

- ✅ commit 이 성공해야만 리스너 실행 → 롤백 시 메시지 안 새 나감 (시나리오 2 차단)
- ✅ 트랜잭션은 DB 작업만 담음 — 짧음
- ✅ 도메인(`FcmTokenService`) / 인프라(`FcmTokenKafkaPublisher`) 분리
- ✅ 같은 이벤트에 미래 리스너(audit, 메트릭, 캐시 무효화) 추가 쉬움

### C. Outbox 패턴 — 운영 단계 검토

```
@Transactional
public void register(...) {
    fcmTokenRepository.save(token);
    outboxRepository.save(new OutboxEvent(...));   // DB 와 같은 트랜잭션
}

// 별도 polling worker
while (true) {
    var pending = outboxRepository.findUnsent();
    pending.forEach(e -> { kafkaTemplate.send(...); markSent(e); });
    sleep(...);
}
```

- ✅ DB 와 outbox INSERT 가 같은 트랜잭션 → 진짜 원자성
- ✅ Kafka 일시 장애 / 앱 crash 후에도 worker 가 재시도
- ❌ 인프라 추가 (outbox 테이블 + worker + 모니터링) → 운영 복잡도 ↑

---

## 3. `AFTER_COMMIT` 리스너의 정확한 동작

### 동기/비동기

**동기**. commit 한 쓰레드에서 그대로 이어서 실행.

```
[register() 의 쓰레드]
register()
  ├─ DB UPSERT
  ├─ publishEvent              ← 큐잉만, 즉시 실행 X
  └─ @Transactional commit
        ↓ 같은 쓰레드에서 이어서
  onFcmTokenChanged()          ← 동기 호출
    └─ kafkaTemplate.send(...) ← 비동기 enqueue (즉시 리턴)
        ↓
  register() 리턴 → 컨트롤러로 응답
```

다만 `kafkaTemplate.send()` 가 producer accumulator 에 enqueue 만 하고 즉시 리턴 →
호출자가 보는 지연은 ≈ 0 ms. **효과적으로 비동기처럼 보이지만 엄밀히는 동기**.

### 동기로 두는 이유 (의도된 디자인)

1. **트랜잭션 컨텍스트 살아있음** — MDC, SecurityContext 등 ThreadLocal 그대로
2. **send 자체가 이미 비동기** — `@Async` 한 번 더 씌울 이유 없음
3. **에러 전파 명확** — `whenComplete` 콜백으로 잡기 쉬움
4. **단순함** — thread pool / 비동기 컨텍스트 손실 같은 운영 이슈 없음

### `@Async` 가 필요한 시점

리스너 안에서 **무거운 동기 작업**을 추가할 때:
- 외부 API blocking call
- 큰 페이로드 변환
- DB 추가 쿼리

지금은 send → enqueue 라 호출자 블로킹 거의 없음 → `@Async` 불필요.

### 트랜잭션 외부에서 publish 하면?

`@TransactionalEventListener` 는 **트랜잭션이 없으면 리스너가 그냥 안 돌아감**. `FcmTokenService`,
`UserNotificationSettingService`, `UserService.toggleFollow` 모두 `@Transactional` 이 보장돼야 한다.

---

## 4. `AFTER_COMMIT` 도 못 잡는 시나리오

옵션 B 도 완벽한 게 아님. 남은 위험:

### 시나리오 X1: commit 후 send 실패

```
DB commit ✅ → 리스너 진입 ✅ → kafkaTemplate.send() 네트워크 실패 ❌
```

- DB 는 새 토큰 있음
- Kafka 메시지 안 감
- chat-service 카피본 stale

### 시나리오 X2: JVM crash 직전 enqueue

```
DB commit ✅ → 리스너 진입 ✅ → send() accumulator enqueue ✅
→ JVM kill (OOM, k8s eviction, OS panic) → 네트워크 전송 X
```

- `whenComplete` 콜백 실행 전이라 **로그도 안 남음**
- 모니터링으로도 못 잡음 — 진짜 위험한 케이스

### 시나리오 X3: "첫 등록 후 변경 없음" + 누락

- 사용자가 FCM 토큰 처음 등록 → 그 메시지 누락
- 그 디바이스에서 토큰 갱신/재등록 없음
- compacted topic 의 자연 복구가 안 통함 ("다음 변경" 이 영원히 안 일어남)
- → 영구 stale, 알림 영영 안 감

---

## 5. 도메인 특성 — compacted topic 의 자연 복구

이 프로젝트의 두 동기화 토픽(`user.notification-settings`, `user.fcm-tokens`) 은 **compacted**.
이게 신뢰성 부담을 크게 줄여준다:

- compacted 는 **"key 의 최신 상태"** 만 의미 있음
- 누락된 이전 메시지는 다음 변경이 일어나면 무의미해짐
- 즉 "stale 기간 = 다음 변경까지" 일 뿐, **영원한 누락이 아님** (시나리오 X3 제외)

이 특성 때문에 토이/초기 단계엔 outbox 까지 안 가도 되는 합리적 근거가 됨.

알림 이벤트 토픽(`user.notifications`) 은 일반 토픽이라 누락이 곧 알림 누락이지만, 도메인 특성상
"missing one push" 가 catastrophic 하지 않음 (은행 송금 같은 critical 도메인이 아님).

---

## 6. 신뢰성 단계 — 어디까지 갈 것인가

| 단계 | 보호 범위 | 비용 | 적용 시점 |
|---|---|---|---|
| **0. 무방비 send** | 없음 | 0 | 안 씀 |
| **1. AFTER_COMMIT 리스너 (현재)** | 시나리오 2 차단 (롤백 누출) | 0 (Spring 기본 기능) | 토이 / 초기 운영 |
| **2. + 로그 + 운영 알림** | X1 인지 가능 | 모니터링 셋업 | 알림 누락이 인지 가능해야 할 때 |
| **3. + 주기 reconciliation** | X1, X2 일부 복구 | 배치 잡 + 비교 로직 | 카피본 ↔ 원본 일치성 중요할 때 |
| **4. Outbox 패턴** | X1, X2 모두 차단 | 테이블 + worker + 운영 | 알림이 critical 도메인일 때 |

---

## 7. 자동 재발송 = 사실 Outbox

"send 실패하면 재발송하면 되잖아" — 맞는 말이지만 두 갈래.

### 수동 재발송 (단순 로그 + 운영자 개입)
- send 실패 시 `log.error` → 알림(Slack/PagerDuty) → 운영자가 스크립트로 재발송
- 토이 단계엔 충분

### 자동 재발송 = Outbox 다시 발명
다음 질문 다 풀어야 함:
- 실패한 메시지 어디 저장?
- 누가 polling?
- 멱등 보장?
- 무한 루프 방지?
- 메시지 영구화 vs 메모리?

이 답이 곧 outbox. 그래서 **자동 재발송 원하면 직접 구현 말고 표준 outbox 패턴 도입**이 안전함.

---

## 8. 이 프로젝트의 결정

**지금 단계: 옵션 B (AFTER_COMMIT) + 로그**.

이유:
- compacted topic 의 자연 복구로 영구 누락 위험 작음
- 알림 도메인이 catastrophic 도메인 아님
- send 자체가 retry=3 + idempotent producer + acks=all 로 단순 실패엔 강함
- outbox 도입 비용 > 현재 위험 비용

### Outbox 로 옮길 트리거

다음 중 하나라도 발생하면 검토 시점:

1. 알림 누락이 비즈니스 사고로 이어진 실제 사례 발생
2. "자동 재발송" 이 운영 요구사항으로 올라옴
3. compacted 가 아닌 새 토픽에 대해 강한 신뢰성 필요
4. 시나리오 X3 (영구 stale) 가 실제 빈도 높게 관측됨

### 운영 단계 검토 항목 (outbox 가기 전 단)

- `log.error` 모니터링 → 알림 발송
- chat-service 측 sanity check 로그 ("API 폴백했더니 토큰 있더라" 류) → stale 감지 시그널
- 주기 reconciliation 잡 (user-region row 수 vs chat-service 카피본 row 수 비교)

---

## 9. 한 줄 요약

> DB ↔ Kafka 원자성은 분산 시스템 본질 문제라 try/catch 로 못 푼다. AFTER_COMMIT 이 가장
> 가벼운 절충 — 롤백 누출은 차단하되 commit 후 실패는 안 잡는다. 이 도메인은 compacted topic 의
> 자연 복구 + 알림이 catastrophic 하지 않음 덕분에 그 정도로 충분하고, 진짜 보장 원하면 Outbox.
