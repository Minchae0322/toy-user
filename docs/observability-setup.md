# auth-service Observability Setup

> auth-service 에 Prometheus 메트릭 + Brave/Zipkin 트레이싱 + MDC 로깅을 도입한 변경 요약.
> content-service 의 모니터링 풀세트를 옮기되, auth 의 운영 정책(외부 의존성 장애가 readiness 를 끌어내리지 않게)에 맞춰 조정.

---

## 1. 한 줄 요약

| 영역 | 변경 |
| --- | --- |
| 메트릭 | Actuator + Micrometer 의 Prometheus registry 노출 (`/actuator/prometheus`) |
| 트레이싱 | Brave 브릿지 + W3C `traceparent` 전파 + Zipkin 포맷으로 Tempo 전송 |
| 로깅 | MDC `traceId / spanId / userId` 를 모든 로그 라인에 노출 |
| 관리 포트 | 메인(8081) 과 분리된 **8090** 으로 노출 → main filter chain / context-path `/api` 우회 |
| graceful shutdown | `SIGTERM` 수신 시 in-flight 요청을 30s 까지 보호 |

---

## 2. 변경 파일

### 2.1 `build.gradle`

의존성 3개 추가.

```gradle
// Actuator + Prometheus + Tracing
// - actuator: /actuator/health, /actuator/info, /actuator/prometheus 노출 기반
// - micrometer-registry-prometheus: Prometheus scrape 포맷 노출
// - micrometer-tracing-bridge-brave: W3C traceparent 전파 + MDC(traceId/spanId) 주입
// - zipkin-reporter-brave: Tempo/Zipkin endpoint 로 span 전송
implementation 'org.springframework.boot:spring-boot-starter-actuator'
implementation 'io.micrometer:micrometer-registry-prometheus'
implementation 'io.micrometer:micrometer-tracing-bridge-brave'
implementation 'io.zipkin.reporter2:zipkin-reporter-brave'
```

**왜 Brave + Zipkin 조합인가**
- content-service 와 동일한 스택 → MSA 간 trace 전파 시 propagation 포맷이 같음
- Spring Boot 3.x 가 `micrometer-tracing` 을 기본 추상화로 채택, Brave 가 가장 가벼움
- Tempo 는 Zipkin v2 endpoint 를 그대로 받아줌 → 별도 OTLP 익스포터 불필요

---

### 2.2 `application.yml` (공통)

#### 2.2.1 graceful shutdown + 서비스 이름

```yaml
server:
  shutdown: graceful                            # Pod 종료 시 in-flight 요청 보호

spring:
  application:
    name: auth-service                          # 메트릭 application= 라벨, Tempo service.name= 라벨
  lifecycle:
    timeout-per-shutdown-phase: 30s             # graceful shutdown 최대 대기
```

- `server.shutdown: graceful` 만으로는 Tomcat 만 멈추므로, `spring.lifecycle.timeout-per-shutdown-phase` 와 짝으로 사용
- k8s preStop sleep 과 합쳐 SIGTERM → 종료 윈도우를 확보

#### 2.2.2 관리 포트 8090 분리

```yaml
management:
  server:
    port: 8090
  endpoints:
    web:
      base-path: /actuator                      # 8090 분리 시 main 의 context-path /api 와 무관
      exposure:
        include: health, info, prometheus
```

- **메인 포트(8081) 에는 `/actuator` 가 노출되지 않음** → SecurityFilterChain 통과 불필요, 별도 예외 룰 없음
- 8090 은 `0.0.0.0` 바인딩 → **외부 노출은 NetworkPolicy/SG 로 차단해야 함**
- vmagent / Alloy 가 cluster 내부에서 `:8090/actuator/prometheus` 로 scrape

#### 2.2.3 health / probes / readiness group

```yaml
management:
  endpoint:
    health:
      show-details: never                       # 외부에 DB/Redis 내부 상태 노출 차단
      probes:
        enabled: true                           # k8s liveness/readiness probe 용 endpoint 활성화
      group:
        liveness:
          include: livenessState
        # readiness 는 readinessState 만 포함 — auth 운영 정책상 외부 의존성(DB/Redis/Kafka) 장애로
        # readiness 를 끌어내리지 않는다. dev/prod yaml 의 health.{db,redis,kafka}.enabled=false 와 일관.
        # 외부 의존성 장애는 별도 메트릭/알림(hikari.pending, redis up, consumer lag)으로 잡는다.
        readiness:
          include: readinessState
```

**왜 readiness group 에 `db, redis` 를 안 넣었나** (auth 특화 결정)

| 옵션 | 동작 | 채택 여부 |
| --- | --- | --- |
| `readinessState, db, redis` (content-service 식) | DB/Redis 잠시만 죽어도 readiness DOWN → k8s 가 Pod 트래픽 끊음 | ❌ auth 정책과 충돌 |
| `readinessState` 만 | 외부 장애는 별도 메트릭으로 감지, readiness 는 앱 내부 상태만 반영 | ✅ 채택 |

auth 는 DB/Redis 일시 단절이 전체 서비스 장애로 증폭되는 것을 막기 위해, readiness probe 가 외부 의존성에 끌려가지 않는 정책을 유지.

#### 2.2.4 메트릭 — 카디널리티 필터 + SLO 버킷

```yaml
management:
  metrics:
    tags:
      application: ${spring.application.name}   # 모든 메트릭에 application=auth-service 라벨 부착
    distribution:
      percentiles-histogram:
        http.server.requests: true              # Histogram → Grafana 에서 heatmap/percentile 계산 가능
      percentiles:
        http.server.requests: 0.5, 0.95, 0.99
      slo:                                      # SLO 버킷 — Apdex / burn-rate 알림용
        http.server.requests: 100ms, 200ms, 500ms, 1s, 2s
      minimum-expected-value:
        http.server.requests: 10ms
      maximum-expected-value:
        http.server.requests: 10s
    enable:
      # 핵심
      jvm.memory: true
      jvm.gc: true
      jvm.threads: true
      hikaricp: true
      http.server.requests: true
      tomcat.threads: true
      logback: true
      # 비활성화 (카디널리티 폭증 방지)
      jvm.classes: false
      jvm.buffer: false
      jdbc: false
      tomcat.cache: false
      tomcat.servlet: false
```

**비활성화한 메트릭 군의 의미**
- `jvm.classes` / `jvm.buffer`: 자주 안 보는데 시리즈 수만 많음
- `jdbc`: HikariCP 가 이미 더 좋은 메트릭 제공
- `tomcat.cache` / `tomcat.servlet`: 서블릿/리소스 캐시 단위로 라벨이 폭증

#### 2.2.5 tracing

```yaml
management:
  tracing:
    propagation:
      type: w3c                                 # MSA 간 trace 전파 — W3C traceparent 표준 (content/chat 동일)
    sampling:
      probability: ${TRACING_SAMPLING_RATE:1.0} # 로컬/dev 는 1.0, 운영은 0.1 등으로 환경변수 제어
  zipkin:
    tracing:
      endpoint: ${TEMPO_ZIPKIN_ENDPOINT:http://tempo.monitoring:9411/api/v2/spans}
```

- **새 환경변수 2개**: `TRACING_SAMPLING_RATE`, `TEMPO_ZIPKIN_ENDPOINT`
- 운영에선 샘플링 0.1 로 비용 절감, dev/local 은 1.0 으로 모든 요청 추적

#### 2.2.6 MDC 로그 패턴

```yaml
logging:
  pattern:
    # MDC 의 traceId/spanId/userId 를 모든 로그 라인에 포함 → Loki 에서 trace ↔ log 점프(Exemplar) 가능
    # userId 는 JwtFilter 에서 MDC.put 으로 채워야 함 (없으면 NONE)
    level: "%5p [traceId=%X{traceId:-NONE},spanId=%X{spanId:-NONE},userId=%X{userId:-NONE}]"
```

| MDC 키 | 채움 주체 | 자동 여부 |
| --- | --- | --- |
| `traceId` | `micrometer-tracing-bridge-brave` 의 서블릿 필터 | ✅ 자동 |
| `spanId` | 위와 동일 | ✅ 자동 |
| `userId` | **수동** — JwtFilter 에서 `MDC.put("userId", ...)` 호출 필요 | ❌ 별도 작업 (아래 5절 참고) |

---

### 2.3 `application-dev.yml`

기존 management 블록을 정리하고 **dev 한정 health 정책**만 남김. 부모(application.yml) 에서 모두 정의되므로 중복 제거.

```yaml
management:
  # 8090 관리 포트, prometheus/health/info 노출, tracing/metrics 설정은 모두 application.yml 에서 정의.
  # 여기서는 dev 환경 특수 처리(외부 의존성 health 비활성)만 둔다.
  # → 외부에 띄우지 않은 의존성이라도 health 실패로 readiness 가 죽지 않게 함.
  health:
    db:
      enabled: false
    redis:
      enabled: false
    kafka:
      enabled: true
    mongo:
      enabled: false
```

**제거된 항목**
- `endpoints.web.exposure.include: health` — 부모의 `health, info, prometheus` 를 좁혀버려 prometheus 가 안 열림. 제거하여 부모 상속.
- `endpoint.health.probes.enabled: true` — 부모와 중복.

**dev 한정 결정 사항**
- `kafka.enabled: true` — dev 환경에서 알림 발행 동작 확인용. `/actuator/health` 응답에 kafka 브로커 도달성 표시. (readiness group 엔 안 들어가 있으므로 readiness 는 영향 없음.)
- `db/redis: false` — 외부 의존성 미기동 상태에서도 readiness UP 유지.

**알려진 잔재**
- `mongo.enabled: false` 라인은 의존성이 없어 의미 없음 (`MongoHealthIndicator` 미등록). IDE 가 "Unknown configuration property" 노란불 표시. **TODO: 라인 제거**.

---

### 2.4 `application-prod.yml`

dev 와 동일한 구조로 정리. prod 한정 정책 강화.

```yaml
management:
  # 8090 관리 포트, prometheus/health/info 노출, tracing/metrics 설정은 모두 application.yml 에서 정의.
  # prod 에서는 외부 의존성(DB/Redis/Kafka) 이 실제로 떠 있어야 하므로 health 체크를 끄지 않는 게 정상이지만,
  # 기존 운영 정책상 readiness 가 외부 의존성 장애에 끌려가지 않도록 비활성 유지.
  # → DB/Redis 장애는 별도 알림(consumer lag, hikari pending 등)으로 잡는다.
  health:
    db:
      enabled: false
    redis:
      enabled: false
    kafka:
      enabled: false
```

**dev 와의 차이**
- `kafka.enabled: false` — 운영에서는 kafka 일시 단절이 readiness 가 아닌 별도 알림(consumer lag, producer error rate)으로 감지되도록.
- `mongo` 라인 자체 제거 — 의존성 없는 indicator 라 IDE 노란불 원인이라 정리.

---

## 3. 새로 추가된 환경변수

| 변수 | 기본값 | 용도 |
| --- | --- | --- |
| `TRACING_SAMPLING_RATE` | `1.0` | trace 샘플링 비율 (운영 0.1 권장) |
| `TEMPO_ZIPKIN_ENDPOINT` | `http://tempo.monitoring:9411/api/v2/spans` | trace span 송신 endpoint |
| `SWAGGER_ENABLED` | `true` | swagger 노출 토글 (운영 false 권장) |

---

## 4. 핵심 정책 결정 요약

### 4.1 왜 관리 포트를 8090 으로 분리했나
- main 포트(8081) 에 `/actuator` 를 두면 `securityMatcher` / context-path `/api` 와 충돌하고 별도 예외 룰 필요
- 8090 은 SecurityFilterChain 자체를 거치지 않음 → 인증/세션 처리 없이 깔끔하게 분리
- 외부 노출 차단은 K8s NetworkPolicy / AWS SG 레이어에서 처리

### 4.2 왜 content-service 풀세트를 그대로 안 옮겼나
- auth 의 운영 정책(외부 의존성 장애 ↛ readiness DOWN) 과 content 의 정책이 다름
- 풀세트 그대로 옮기면 readiness group 에 `db, redis` 가 들어가 정책 충돌
- auth 특화 조정: readiness group `readinessState` 만, health.{db,redis,kafka}.enabled false, mongo 라인 제거(prod) / TODO(dev)

### 4.3 왜 SecurityConfig 수정이 없는가
- 관리 포트 분리(8090) 로 인해 `/actuator/**` 는 main filter chain 을 거치지 않음
- 따라서 SecurityConfig 에 `/actuator/**` 예외 룰 추가 불필요

---

## 5. 후속 작업 (TODO)

### 5.1 JwtFilter 에 MDC.userId 추가 (필수)

현재 코드에는 `MDC.put` 호출이 **없음**. 따라서 로그 패턴의 `userId=%X{userId:-NONE}` 가 항상 `NONE` 으로 찍힘. JwtFilter 의 `doFilterInternal` 을 try-finally 로 감싸야 함.

```java
import org.slf4j.MDC;

@Override
protected void doFilterInternal(HttpServletRequest request,
                                HttpServletResponse response,
                                FilterChain filterChain) throws ServletException, IOException {

    log.info(">>>> JwtFilter 진입, URI: {}", request.getRequestURI());
    String token = tokenProvider.resolveAccessToken(request);

    try {
        if (StringUtils.hasText(token) && tokenProvider.validateToken(token)) {
            Long userId = tokenProvider.getUserId(token);

            // 로그 패턴의 %X{userId} 에 채워짐 → Loki 쿼리에서 userId 로 필터 가능
            MDC.put("userId", String.valueOf(userId));

            // ... 기존 인증 처리
        }
        // ... 기존 filterChain.doFilter / 401 처리
    } finally {
        // ThreadLocal 누수 방지 — Tomcat 스레드풀에서 이전 요청의 userId 가 다음 요청 로그에 잔존하는 것 차단
        MDC.remove("userId");
    }
}
```

**비인증 경로 (`/api/login`, `/api/oauth2/*` 등)** 는 `shouldNotFilter` 에서 JwtFilter 자체가 통과되므로 그쪽 로그는 `userId=NONE` 으로 찍힘 — 정상.

### 5.2 dev yaml 의 `mongo.enabled: false` 라인 제거

의존성 없는 indicator 라 IDE 노란불 원인. prod 에선 이미 제거됨.

### 5.3 인프라 측 작업

- K3s 클러스터에 Alloy 설치 (또는 Grafana Cloud `k8s-monitoring` Helm chart)
- 8090 포트는 NetworkPolicy/SG 로 cluster/VPC 내부만 허용
- 운영 환경변수 `TRACING_SAMPLING_RATE=0.1`, `TEMPO_ZIPKIN_ENDPOINT=<실주소>` 설정

---

## 6. 동작 검증 방법 (로컬)

```bash
# 1. 부팅 후 메인 포트는 정상
curl http://localhost:8081/api/...

# 2. 8090 에 prometheus 메트릭 노출 확인
curl http://localhost:8090/actuator/prometheus | head -20

# 3. health probe 확인
curl http://localhost:8090/actuator/health/liveness
curl http://localhost:8090/actuator/health/readiness

# 4. 트레이싱 — 요청 한 번 보내고 로그에서 traceId 확인
# 패턴: ... [traceId=abc123...,spanId=def456...,userId=NONE] ...
```
