<div align="center">

# 🧳 요거뜨 (Yogurtte) — Auth / User Service

**요즘 뜨는 아이템의 순위, 유저들이 직접 만듭니다** — 실시간 아이템 랭킹 커뮤니티

[yogurtte.com](https://yogurtte.com)

![Java](https://img.shields.io/badge/Java-17-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.1-6DB33F?logo=springboot&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-RDS-4479A1?logo=mysql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-Cache-DC382D?logo=redis&logoColor=white)
![Kafka](https://img.shields.io/badge/Kafka-Event-231F20?logo=apachekafka&logoColor=white)
![OAuth2](https://img.shields.io/badge/OAuth2-Apple%20%C2%B7%20Google%20%C2%B7%20Naver%20%C2%B7%20GitHub-4285F4?logo=google&logoColor=white)
![CI/CD](https://img.shields.io/badge/GitHub%20Actions-GitOps-2088FF?logo=githubactions&logoColor=white)

</div>

---

## 📌 소개

**요거뜨**는 실시간 아이템 랭킹 커뮤니티입니다. 자랑하고 싶은 아이템은 피드에 올리고, 순위가 궁금한 아이템은 요거픽(투표 배틀)에 올려 가립니다. 그 참여가 모여 '지금 가장 핫한 아이템' 랭킹이 만들어집니다.

이 레포는 그중 **인증/회원 서비스**입니다. 회원 가입과 로그인, JWT 발급, 소셜 로그인, 팔로우, 개인정보 동의까지 — "사용자가 누구인지"에 대한 모든 것을 책임지며, 다른 서비스들은 여기서 발급한 토큰과 사용자 정보를 신뢰하고 동작합니다.

### 요거뜨 서비스 구성

| 레포 | 역할 |
|---|---|
| [toy-client](https://github.com/Minchae0322/toy-client) | Vue 3 프론트엔드. 웹과 iOS/Android 앱(Capacitor)을 하나의 코드로 서빙 |
| **toy-user** (이 레포) | 회원, 인증, 소셜 로그인, 팔로우, 알림 설정 |
| [toy-content](https://github.com/Minchae0322/toy-content) | 배틀, 피드, 제품, 보상 등 콘텐츠 도메인 |
| [toy-chat](https://github.com/Minchae0322/toy-chat) | 실시간 채팅과 푸시 알림 발송 |

전체 인프라는 AWS 위 K3s 클러스터에서 GitOps로 운영됩니다. 아키텍처 그림은 [toy-content README](https://github.com/Minchae0322/toy-content#%EF%B8%8F-시스템-아키텍처)에 있습니다.

---

## ✨ 담당 기능

| 기능 | 설명 |
|---|---|
| **회원** | 가입, 프로필, 비밀번호 변경, 소프트 딜리트 방식의 탈퇴 |
| **로그인 / 토큰** | 폼 로그인과 JWT 발급, refresh 토큰 재발급 |
| **소셜 로그인** | Apple, Google, Naver, GitHub. 웹 브라우저 흐름과 모바일 앱 네이티브 흐름을 모두 지원합니다. |
| **팔로우** | 팔로우 토글과 팔로워/팔로잉 목록 |
| **이메일** | 가입 이메일 인증 코드, 비밀번호 재설정. 발송 이력을 별도 테이블로 남깁니다. |
| **개인정보 동의** | 처리방침 버전 기반 동의 관리. 방침이 개정되면 기존 사용자에게 재동의를 요구합니다. |
| **알림 설정** | 카테고리·채널별 알림 on/off의 원본 저장소. 변경되면 Kafka로 chat 서비스에 전파합니다. |
| **위치 검색** | 카카오 로컬 API 프록시. 검색 결과는 Redis에 TTL 캐시 |
| **내부 조회 API** | content, chat 서비스가 사용자 정보를 조회하는 서비스 간 전용 API |

---

## 🔐 인증 설계

이 서비스에서 가장 공들인 부분입니다.

### 토큰 발급과 회전

- Access 토큰(1시간)은 응답 본문으로, refresh 토큰(30일)은 **HttpOnly + Secure 쿠키**로 내려줍니다. JS에서 refresh 토큰에 접근할 수 없으므로 XSS로 탈취되지 않습니다.
- refresh 토큰 원본은 DB에도 저장해두고, 재발급 요청이 올 때마다 대조합니다. **저장된 값과 다른 refresh 토큰이 들어오면 탈취로 의심하고 해당 사용자의 토큰을 전부 무효화**합니다. 재발급마다 refresh 토큰 자체도 새로 회전시킵니다.
- 모바일 앱은 쿠키를 받을 수 없으므로 네이티브 로그인에 한해 딥링크로 토큰을 전달합니다.

### 소셜 로그인 — 웹과 네이티브 이중 지원

- 웹은 Spring OAuth2 Login의 표준 흐름을 탑니다.
- 모바일 앱은 네이티브 SDK가 받아온 자격증명을 REST로 직접 검증합니다. Apple과 Google은 id_token의 서명을 JWKS 공개키로 검증하고, Naver는 access token으로 프로필 API를 호출해 확인합니다.
- Apple은 client_secret을 고정값이 아닌 **ES256 서명 JWT로 매번 생성**해야 하는데, 이를 `AppleClientSecretGenerator`로 자동화했습니다.
- 탈퇴한 사용자가 소셜 로그인으로 재가입해 계정이 중복 생성되는 것을 막기 위해, 비활성 계정까지 포함해 먼저 조회한 뒤 재로그인을 차단합니다.

### 다른 서비스는 어떻게 검증하나

content와 chat은 매 요청마다 이 서비스를 호출하지 않습니다. HS256 시크릿을 공유해 **각자 로컬에서 토큰을 검증**하고, 사용자 프로필이 필요할 때만 내부 API(`X-API-Key` 인증)로 조회해 Redis에 캐시합니다.

---

## 📡 서비스 간 연동

- **내부 API** — `/external/users` 경로를 별도 SecurityFilterChain으로 분리하고 API Key로 인증합니다. 단건/다건 사용자 조회, 팔로잉 목록, FCM 토큰, 알림 설정을 제공합니다.
- **Kafka** — 알림 이벤트, 알림 설정 변경, FCM 토큰 변경을 각각의 토픽으로 발행합니다. 설정과 토큰 토픽은 compacted 토픽이라 chat 서비스가 언제 구독을 시작해도 최신 상태를 복원할 수 있습니다.
- **발행 신뢰성** — DB 커밋과 Kafka 발행이 어긋나지 않도록 `@TransactionalEventListener(AFTER_COMMIT)` 이후에만 발행합니다. Kafka가 안 될 때를 대비해 REST 조회 폴백도 함께 둡니다.

관측성은 서비스 공통 표준을 따릅니다 — Prometheus 메트릭, W3C traceparent 기반 Tempo 트레이싱, traceId/userId MDC 로그 상관관계, actuator 관리 포트(8090) 분리.

---

## 🛠️ 기술 스택

| 분류 | 기술 |
|---|---|
| Language / Framework | Java 17, Spring Boot 3.2.1, Spring Security, OAuth2 Client, Spring Data JPA, QueryDSL |
| Database | MySQL(RDS), Redis — 이메일 인증 코드, 위치 검색 캐시 |
| Messaging | Apache Kafka — 알림/설정/토큰 이벤트 발행 |
| Infra | AWS EC2 · RDS · S3, K3s, Docker, SMTP 메일 |
| Observability | Micrometer, Prometheus, Tempo, Grafana |
| CI/CD | GitHub Actions, GHCR, kustomize 기반 GitOps 배포 |

---

## 📂 프로젝트 구조

```
src/main/java/com/example/toyauth/app
├── user            # 회원 도메인 — 가입, 프로필, 탈퇴, 개인정보 동의, FCM 토큰
├── auth            # 로그인과 토큰 발급, 소셜 로그인 (웹 + 네이티브)
├── follow          # 팔로우 관계
├── region          # 지역 계층 도메인 (자기참조 트리)
├── location        # 카카오 위치 검색 프록시
├── notification    # 알림 설정의 원본 저장소, Kafka 발행
├── email           # 메일 발송과 발송 이력 감사
├── file            # 프로필 이미지 업로드 (S3, presigned URL)
├── external        # 서비스 간 내부 조회 API
├── common          # JWT 필터, 커스텀 어노테이션, 예외 계층
└── config          # Security, OAuth2, Kafka, Redis, S3 설정
```

---

## 🚀 실행

```bash
# 빌드 (테스트 포함)
./gradlew build

# 로컬 실행 — MySQL/Redis 필요, Kafka는 app.kafka.enabled=false로 생략 가능
./gradlew bootRun --args='--spring.profiles.active=local'
```

- API 서버는 `http://localhost:8081/api` 에서 뜨고, Swagger UI를 제공합니다.
- actuator는 관리 포트인 `http://localhost:8090/actuator` 에서 확인할 수 있습니다.
