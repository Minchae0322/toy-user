# Security Session Policy 변경 문서

## 변경 요약

`SecurityConfig.jwtFilterChain` 의 세션 관리 전략을 다음과 같이 바꿨다.

| 항목 | 변경 전 | 변경 후 |
|---|---|---|
| `SessionCreationPolicy` | `STATELESS` | `IF_REQUIRED` |
| `SecurityContextRepository` | (기본값: `RequestAttributeSecurityContextRepository`) | **명시적으로** `RequestAttributeSecurityContextRepository` |

핵심 의도: **OAuth2 인가 코드 플로우 동안만** HTTP 세션을 쓰고, **JWT 인증 호출은 여전히 100% 무세션**으로 유지한다.

---

## 왜 바꿨나

### 문제 상황

Apple OAuth2 콜백 시 `invalid_request` 에러:

```
ERROR LoginFailureHandler - OAuth2 콜백 진입 정보:
  method=POST uri=/api/login/oauth2/code/apple
  paramKeys=[code]              ← state 검증 불가
  jsessionidPresent=false       ← 세션 자체가 없음
ERROR LoginFailureHandler - OAuth2 로그인 실패: error=invalid_request
```

### 근본 원인

OAuth2 인가 코드 플로우는 **본질적으로 stateful** 이다.

1. `/oauth2/authorization/apple` 진입 → Spring 이 `OAuth2AuthorizationRequest`(state, PKCE, redirect_uri 등)를 **HTTP 세션에 저장**
2. Apple 이 콜백 → 세션에서 꺼내 state 비교

`SessionCreationPolicy.STATELESS` 였기 때문에 1번 저장이 깨졌고, 결과적으로 콜백에서 비교 대상이 없어 무조건 거부.

---

## 변경 후 동작 흐름

### A) JWT API 호출 (대다수 일반 요청)

```
Client ──[Authorization: Bearer xxx]──> JwtFilter
                                        ├─ 토큰 검증
                                        └─ SecurityContextHolder 에 인증 채움
                                              │
                                              ▼
                              RequestAttributeSecurityContextRepository
                              (요청 속성에만 저장 → 응답 후 폐기)
                                              │
                                              ▼
                                  ✅ 세션 생성 안 됨
                                  ✅ JSESSIONID 발급 안 됨
```

### B) OAuth2 로그인 흐름 (Apple/Google/Naver)

```
1. Client ──> /oauth2/authorization/apple
              ├─ AppleAware Resolver: response_mode=form_post 추가
              ├─ state, nonce 생성
              └─ HttpSessionOAuth2AuthorizationRequestRepository
                 .saveAuthorizationRequest()
                       │
                       ▼  IF_REQUIRED 라서 세션 생성 가능
                 [HTTP Session 생성]
                 [JSESSIONID 쿠키 응답 — SameSite=None; Secure]
                       │
2. Browser ──redirect──> appleid.apple.com/auth/authorize
3. User 로그인 후
   appleid.apple.com ──form_post──> /api/login/oauth2/code/apple
                                    (Cookie: JSESSIONID=...; SameSite=None 덕분에 동봉됨)
                       │
4. OAuth2LoginAuthenticationFilter
   ├─ 세션에서 저장된 OAuth2AuthorizationRequest 로드
   ├─ state 검증 ✅
   ├─ AppleAware Token Client 로 client_secret(JWT) 동적 생성 후 토큰 교환
   ├─ AppleOidcUserService 로 사용자 정보 추출/저장
   └─ LoginSuccessHandler 호출
                       │
5. LoginSuccessHandler
   └─ JWT 발급 후 응답
                       │
6. 이후 호출은 JWT 만 사용 → 세션은 사실상 방치되고 만료됨
```

---

## 보안 관점 영향

### 그대로 유지되는 것

- **JWT API 호출은 여전히 무세션**: `RequestAttributeSecurityContextRepository` 가 SecurityContext 를 세션에 저장하지 못하게 차단. 단순 `IF_REQUIRED` 만 했을 때 발생할 수 있는 "JWT 호출에서도 JSESSIONID 가 발급되는" 부작용을 막음.
- **CSRF 비활성화**: REST + JWT 패턴이라 그대로 disable. OAuth2 의 state 파라미터가 OAuth 흐름의 CSRF 방어 역할.

### 새로 생기는 것

- **OAuth2 핸드셰이크 동안만 임시 세션 발생**: Apple 로그인 시작 ~ 콜백 처리 사이에만 JSESSIONID 가 살아있음. 성공 후 클라이언트는 JWT 만 쓰니 세션은 자연 만료.
- **`SameSite=None; Secure` JSESSIONID**: Apple 의 `form_post` 가 cross-site POST 라 `Lax` 면 쿠키 동봉 불가 → `None` 필수. CSRF 위험은 OAuth2 state 검증으로 상쇄.

---

## 개선할 점

### 1. 세션 스토어 외부화 (운영 환경 필수)

현재 톰캣 인메모리 세션 → 멀티 인스턴스 환경에서 OAuth2 콜백이 다른 인스턴스로 가면 세션 미발견으로 실패.

**해결**: Spring Session + Redis. `RedisConfig` 가 이미 있으니 의존성/설정만 추가.

```gradle
implementation 'org.springframework.session:spring-session-data-redis'
```

```yaml
spring:
  session:
    store-type: redis
    timeout: 5m  # OAuth 흐름은 짧으니 짧게
```

### 2. 진짜 STATELESS 로 가는 경로 (선택)

세션 자체를 없애고 싶다면 `AuthorizationRequestRepository` 를 쿠키 기반으로 교체:

- 인가요청을 직렬화 + 암호화 → `oauth2_auth_request` 쿠키에 저장
- 콜백에서 쿠키 복호화 후 state 검증
- 쿠키도 `SameSite=None; Secure; HttpOnly` 로 발급

장점: 세션 불필요, 인스턴스 무상태 유지
단점: 구현 코드량 + 쿠키 크기 (~2KB) + 키 관리

당장은 옵션 1(Redis 세션)이 ROI 가 좋음.

### 3. 세션 타임아웃 단축

OAuth 핸드셰이크는 보통 30초~수 분 내 종료. 기본 30분 세션 타임아웃은 과함. 세션이 OAuth 용도밖에 없으니 5분 이하로 줄이는 것이 안전.

### 4. 세션 고정 공격 방지 확인

`sessionFixation().migrateSession()` 명시 권장. 기본값이 그렇긴 하지만 OAuth2 로그인 직후 세션 ID 가 회전되는지 보장.

### 5. `internalApiFilterChain` 는 그대로

API Key 기반 내부 API 체인은 OAuth2 와 무관하니 `STATELESS` 유지. 변경 없음.

### 6. 모니터링 지표

다음을 추적하면 좋다:
- `oauth2.login.success` / `oauth2.login.failure` 카운터 (provider 별 라벨)
- 세션 생성/소멸 추이 (OAuth 흐름 외에 새는 곳 없는지)
- 콜백 단계별 실패 원인 (`invalid_state`, `invalid_redirect`, `invalid_client`)

---

## 변경된 파일

`src/main/java/com/example/toyauth/app/config/SecurityConfig.java`

```java
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

// jwtFilterChain 내부
.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
.securityContext(context -> context
    .securityContextRepository(new RequestAttributeSecurityContextRepository()))
```

---

## 관련 커밋 맥락

- `df7be48` Apple/Google/Naver OAuth2 통합
- `b344343` Apple authorizationRequestResolver 의 ClientRegistrationRepository null 이슈 수정
- `4ea4ee5` LoginFailureHandler 진단 로그 추가
- `70d340c` Apple `response_mode=form_post` 강제 + 세션 쿠키 `SameSite=None`
- (이번 변경) Session policy `IF_REQUIRED` + SecurityContext 는 request 속성 저장
