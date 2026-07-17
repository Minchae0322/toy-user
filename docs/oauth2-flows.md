# OAuth2 로그인 흐름

웹(Spring OAuth2 자동 흐름) + 네이티브 앱(Capacitor) 두 방식을 함께 지원한다.
provider 별로 흐름이 조금씩 달라서 한 곳에 정리.

## 지원 매트릭스

| Provider | 웹 흐름 | 네이티브(Capacitor) | 네이티브 검증 방식 |
|---|---|---|---|
| Apple | ✅ (`/login/oauth2/code/apple`) | ✅ `POST /login/apple/native` | id_token + JWKS 서명 검증 (OIDC) |
| Google | ✅ (`/login/oauth2/code/google`) | ✅ `POST /login/google/native` | id_token + JWKS 서명 검증 (OIDC) |
| Naver | ✅ (`/login/oauth2/code/naver`) | ✅ `POST /login/naver/native` | access_token 으로 `/v1/nid/me` 호출 |
| GitHub | ✅ (`/login/oauth2/code/github`) | ❌ (네이티브 SDK 없음 — 웹 흐름만) | — |
| Kakao | ✅ (Spring 자동) | (미구현 — Naver 패턴으로 추가 가능) | access_token 으로 `/v2/user/me` 호출 |

웹 흐름은 Spring OAuth2 Login 이 자동 처리하므로 별도 컨트롤러가 없다.
네이티브 흐름은 직접 작성한 REST 엔드포인트를 사용한다.

## 공통 구조 — NativeLoginIssuer

세 가지 네이티브 흐름은 마지막 단계가 동일하다.
`NativeLoginIssuer` 가 그 부분을 담당한다.

```
provider 별 검증 → OAuth2UserProfile 생성
       ↓
NativeLoginIssuer.issue(profile, response)
       ↓
1. (Provider, providerId) 로 User 조회 / 신규 생성
2. JwtProvider 로 자체 access/refresh JWT 발급
3. RefreshToken 엔티티 renew or save
4. refreshToken → HttpOnly + Secure 쿠키
5. LoginResponseDto { accessToken } 반환
```

각 provider 별 native service 는 외부 토큰을 검증해 `OAuth2UserProfile` 까지만 만들면 된다.

## Apple

### 자격증명

| 항목 | yml 키 | 어디서 |
|---|---|---|
| Service ID (웹용 client_id) | `spring.security.oauth2.client.registration.apple.client-id` | Identifiers → Services IDs |
| Bundle ID (iOS native client_id = aud) | `app.oauth2.apple.audiences` | Identifiers → App IDs |
| Team ID | `app.oauth2.apple.team-id` | Membership details |
| Key ID | `app.oauth2.apple.key-id` | Keys 목록 |
| `.p8` private key | `app.oauth2.apple.private-key` | Keys 생성 시 1회 다운로드 |

### 웹 흐름의 특수성

다른 provider 와 달리 Apple 은:
1. **`client_secret` 이 동적 ES256 JWT** — `AppleClientSecretGenerator` 가 매 토큰 요청마다 생성
2. **콜백이 POST `form_post`** — scope 에 email/name 포함 시 Apple 이 자동 적용 (Spring 6 의 `OAuth2LoginAuthenticationFilter` 가 POST 도 처리하므로 별도 설정 없이 동작)
3. **userinfo endpoint 없음** — `id_token` 클레임만 사용 (`AppleOidcUserService`)

이 3가지는 `SecurityConfig.appleAwareTokenResponseClient` 와 `AppleOidcUserService` 로 처리.

### 네이티브 흐름

```
iOS 앱 ─ @capacitor-community/apple-sign-in 플러그인 ─ ASAuthorizationAppleIDProvider
   ↓ identityToken 받음
   ↓ POST /login/apple/native { identityToken }
[AppleNativeAuthService]
   ↓ NimbusJwtDecoder + appleid.apple.com/auth/keys 로 서명 검증
   ↓ iss = https://appleid.apple.com 검증
   ↓ aud ∈ audiences (Bundle ID 또는 Service ID) 검증
   ↓ exp 검증
   ↓ OAuthAttributes.APPLE 매핑 (sub, email)
[NativeLoginIssuer]
   ↓ 자체 JWT 발급
앱 ← { accessToken } + refreshToken Cookie
```

## Google

### 자격증명

Google Cloud Console → APIs & Services → Credentials 에서 OAuth 2.0 Client ID 발급.
**플랫폼별로 별도 Client ID 가 필요**:

| 플랫폼 | Client ID 타입 | 용도 |
|---|---|---|
| iOS | iOS | Capacitor 플러그인 + 네이티브 검증 aud |
| Android | Android | Capacitor 플러그인 + 네이티브 검증 aud |
| 웹 | Web application | Spring OAuth2 웹 흐름 + 네이티브 검증 aud |

| yml 키 | 값 |
|---|---|
| `spring.security.oauth2.client.registration.google.client-id` | Web Client ID |
| `app.oauth2.google.audiences` | iOS / Android / Web Client ID 모두 등록 |

### 웹 흐름

표준 OAuth2. Spring OAuth2 가 자동 처리. `OAuth2Service` (공통) 가 userinfo 호출 후 `OAuthAttributes.GOOGLE` 로 매핑.

### 네이티브 흐름

Apple 과 거의 동일. `GoogleNativeAuthService` 가 다른 점:
- JWKS: `https://www.googleapis.com/oauth2/v3/certs`
- issuer: `https://accounts.google.com`
- `client_secret` JWT 같은 별도 처리 불필요 (네이티브에서는 토큰 교환을 안 함)

## Naver

### 자격증명

Naver Developers (https://developers.naver.com) → 애플리케이션 등록.

| yml 키 | 값 |
|---|---|
| `spring.security.oauth2.client.registration.naver.client-id` | Application Client ID |
| `spring.security.oauth2.client.registration.naver.client-secret` | Application Client Secret |

네이티브 검증은 access_token 만 받으면 되므로 `app.oauth2.naver.*` 같은 별도 properties 가 없다.

### 웹 흐름

표준 OAuth2. Spring OAuth2 가 자동 처리.
`OAuthAttributes.NAVER` 는 응답이 `{ "response": { "id": ..., "email": ... } }` 구조라 `response` 키를 한 번 더 풀어내는 매핑이 들어있다.

### 네이티브 흐름

OIDC 가 아니라서 id_token 검증이 불가능. 대신 access_token 으로 사용자 정보 API 를 직접 호출.

```
앱 ─ Naver SDK (iOS/Android) ─ accessToken 받음
   ↓ POST /login/naver/native { accessToken }
[NaverNativeAuthService]
   ↓ GET https://openapi.naver.com/v1/nid/me  (Authorization: Bearer accessToken)
   ↓ 응답 본문 { resultcode: "00", message: "success", response: { id, email, ... } }
   ↓ resultcode == "00" 검증
   ↓ OAuthAttributes.NAVER 매핑 (response.id, response.email)
[NativeLoginIssuer]
   ↓ 자체 JWT 발급
앱 ← { accessToken } + refreshToken Cookie
```

**보안 특성:**
- JWT 서명 검증과 달리 매 요청마다 Naver 서버 호출이 일어남
- Naver 장애 시 로그인 불가 (Apple/Google 은 JWKS 캐싱 가능)
- 토큰 위조는 불가능 — Naver 가 직접 검증해주기 때문
- 따라서 OIDC 보다 약간 느릴 뿐 안전성은 동등

## 클라이언트 사용 예시 (Capacitor)

```typescript
// Apple (iOS only)
import { SignInWithApple } from '@capacitor-community/apple-sign-in';
const apple = await SignInWithApple.authorize({
  clientId: 'com.jmcabc0322.yogurt',          // Bundle ID
  redirectURI: 'https://yogurtte.com/...',     // 형식상 필요
  scopes: 'email name',
  state: '...',
});
await fetch('/api/login/apple/native', {
  method: 'POST',
  credentials: 'include',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ identityToken: apple.response.identityToken }),
});

// Google (iOS + Android)
import { GoogleAuth } from '@codetrix-studio/capacitor-google-auth';
await GoogleAuth.initialize({
  clientId: '<WEB_CLIENT_ID>',                 // serverClientId
  scopes: ['profile', 'email'],
});
const google = await GoogleAuth.signIn();
await fetch('/api/login/google/native', {
  method: 'POST',
  credentials: 'include',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ idToken: google.authentication.idToken }),
});

// Naver (iOS + Android)
import { NaverLogin } from 'capacitor-naver-login'; // 커뮤니티 플러그인
const naver = await NaverLogin.login();
await fetch('/api/login/naver/native', {
  method: 'POST',
  credentials: 'include',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ accessToken: naver.accessToken }),
});
```

세 응답 모두 동일한 형태:
```json
{ "accessToken": "<자체 JWT>" }
```
+ HttpOnly `refreshToken` 쿠키 자동 설정.

## 환경변수 정리

| 변수 | 용도 | 예시 |
|---|---|---|
| `APPLE_CLIENT_ID` | Service ID (웹) | `com.jmcabc0322.yogurt.web` |
| `APPLE_BUNDLE_ID` | App ID (iOS Capacitor) | `com.jmcabc0322.yogurt` |
| `APPLE_TEAM_ID` | Apple 계정 Team ID | `ABCDE12345` |
| `APPLE_KEY_ID` | Sign in with Apple Key ID | `XYZ987ABCD` |
| `APPLE_PRIVATE_KEY` | `.p8` 파일 내용 (PEM) | `-----BEGIN ...` |
| `APPLE_REDIRECT_URI` | 웹 흐름 콜백 URL (HTTPS) | `https://yogurtte.com/api/login/oauth2/code/apple` |
| `GOOGLE_CLIENT_ID` | 웹용 OAuth Client ID | `xxxxx.apps.googleusercontent.com` |
| `GOOGLE_CLIENT_SECRET` | 웹용 OAuth Client Secret | `GOCSPX-...` |
| `GOOGLE_REDIRECT_URI` | 웹 흐름 콜백 URL | `https://yogurtte.com/api/login/oauth2/code/google` |
| `GOOGLE_IOS_CLIENT_ID` | iOS Capacitor 플러그인용 | `xxxxx.apps.googleusercontent.com` |
| `GOOGLE_ANDROID_CLIENT_ID` | Android Capacitor 플러그인용 | `xxxxx.apps.googleusercontent.com` |
| `GOOGLE_WEB_CLIENT_ID` | 네이티브 audience 검증용 (= GOOGLE_CLIENT_ID 와 동일) | 동상 |
| `NAVER_CLIENT_ID` | 웹 흐름용 | `LvLgBDoxDkpt12w_uWf4` |
| `NAVER_CLIENT_SECRET` | 웹 흐름용 | 네이버 개발자 콘솔에서 확인 |
| `NAVER_REDIRECT_URI` | 웹 흐름 콜백 URL | `https://yogurtte.com/api/login/oauth2/code/naver` |

## 운영 체크리스트

### 공통
- 모든 native 엔드포인트는 **HTTPS** 필요. 로컬 테스트는 ngrok 등 터널 필수.
- `LoginResponseDto.accessToken` 은 우리 서비스 자체 JWT (1시간), refreshToken 쿠키는 30일.
- 신규 사용자는 `RandomNicknameUtil` 로 닉네임 자동 생성.

### Apple
- 웹 흐름의 `client_secret` JWT 는 매 요청마다 새로 생성 (캐싱 안 함). `exp` 5개월.
- iOS Capacitor 의 identity_token aud 는 **Bundle ID** — `audiences` 리스트에 누락되면 검증 실패.
- `name` 은 최초 1회 form_post 본문으로만 옴 — 현재 구현은 무시 (랜덤 닉네임 사용).
- Apple Service ID 의 Return URLs 는 `redirect-uri` 와 **글자 단위로 일치**해야 함.

### Google
- 플랫폼별 Client ID 를 **모두 audiences 에 등록**해야 함. iOS/Android 가 다른 ID 를 발급받으므로 둘 다 필요.
- iOS 빌드 시 `Info.plist` 에 reversed Client ID URL scheme 등록 필요 (Capacitor 플러그인 문서 참조).

### Naver
- access_token 은 짧은 수명. 백엔드에서는 1회만 사용 (사용자 정보 조회 후 자체 JWT 로 대체).
- Naver 사용자 정보 API 는 응답에 `resultcode == "00"` 가 아닐 경우 실패로 간주.
- Naver 장애 영향을 받음 — 이 점만 OIDC provider 와 다름.
