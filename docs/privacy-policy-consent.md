# 개인정보 처리방침 동의 — 프론트 연동 가이드

OAuth2 신규 가입자 및 약관 버전 갱신 시 재동의를 받기 위한 백엔드 ↔ 프론트 약속.

## TL;DR

1. 모든 로그인/재발급 응답에 `consentRequired: boolean` 필드가 새로 추가됨.
2. 웹 OAuth2 콜백 리다이렉트 URL 에도 `?consentRequired=true|false` 쿼리가 추가됨.
3. `consentRequired=true` 면 동의 화면 표시 → 동의 시 `POST /user/privacy-policy/consent` 호출.

기존 로그인/회원가입 흐름은 **그대로**. 프론트는 분기 로직만 추가하면 된다.

## 1. 응답 스펙 변경

### 일반 로그인 `POST /login`
```json
{
  "accessToken": "eyJhbGciOi...",
  "consentRequired": true
}
```

### 네이티브 OAuth2 로그인
- `POST /login/apple/native`
- `POST /login/google/native`
- `POST /login/naver/native`

```json
{
  "accessToken": "eyJhbGciOi...",
  "consentRequired": true
}
```

### 토큰 재발급 `POST /reissue`
```json
{
  "accessToken": "eyJhbGciOi...",
  "consentRequired": true
}
```

> **왜 reissue 에도 있나?**
> 약관 버전이 갱신된 시점에 기존 사용자도 다음 reissue 응답에서 `consentRequired=true` 를 받게 된다.
> 프론트는 reissue 응답도 매번 같은 분기 로직으로 처리해주면 자동으로 재동의 유도가 된다.

### 웹 OAuth2 콜백 리다이렉트 (GitHub 등)
Spring OAuth2 자동 흐름은 body 응답이 아니라 프론트 콜백 URL 로 리다이렉트한다.

이전:
```
https://{frontendCallbackUrl}?token=eyJhbGciOi...
```

변경 후:
```
https://{frontendCallbackUrl}?token=eyJhbGciOi...&consentRequired=true
```

모바일 deep link 도 동일하게 추가됨:
```
{mobileCallbackUrl}?token=...&refreshToken=...&consentRequired=true
```

## 2. 동의 제출 API

### `POST /user/privacy-policy/consent`

- **인증**: 필요 (Bearer access token)
- **요청 본문**: 없음
- **응답**: `204 No Content`

서버가 보유한 현재 시행 버전(`app.privacy-policy.current-version`)을 자동으로 기록한다.
프론트는 약관 버전 문자열을 보낼 필요 없음 — 클라가 옛 버전으로 동의 박는 사고를 막기 위함.

```http
POST /user/privacy-policy/consent
Authorization: Bearer eyJhbGciOi...
```

## 3. 프론트 처리 흐름

### 3-1. 네이티브/일반 로그인

```ts
const res = await api.post('/login/google/native', { idToken });
saveAccessToken(res.data.accessToken);

if (res.data.consentRequired) {
  // 동의 화면 표시
  navigate('/consent');
} else {
  navigate('/home');
}
```

### 3-2. 웹 OAuth2 콜백 (GitHub 등)

콜백 페이지에서 쿼리 파라미터를 그대로 읽어 분기.

```ts
// /oauth2/callback 페이지
const params = new URLSearchParams(location.search);
const token = params.get('token');
const consentRequired = params.get('consentRequired') === 'true';

saveAccessToken(token);
navigate(consentRequired ? '/consent' : '/home');
```

### 3-3. 모바일 deep link 콜백 (Capacitor)

```ts
App.addListener('appUrlOpen', ({ url }) => {
  const u = new URL(url);
  const token = u.searchParams.get('token');
  const refreshToken = u.searchParams.get('refreshToken');
  const consentRequired = u.searchParams.get('consentRequired') === 'true';

  saveTokens(token, refreshToken);
  router.replace(consentRequired ? '/consent' : '/home');
});
```

### 3-4. 토큰 재발급 (약관 갱신 캐치)

reissue 응답도 동일한 분기 로직을 태우면, 약관 버전 갱신 시 기존 사용자가 자연스럽게 재동의 화면을 보게 됨.

```ts
const res = await api.post('/reissue');
saveAccessToken(res.data.accessToken);

if (res.data.consentRequired) {
  // 약관 갱신 — 동의 화면으로
  navigate('/consent');
}
```

### 3-5. 동의 제출

```ts
// 사용자가 동의 체크 후 [동의하고 계속하기] 버튼
await api.post('/user/privacy-policy/consent');
navigate('/home');
```

## 4. 동의 화면 UX 가이드 (법적 요건)

개인정보보호법 제15조 제2항 충족 위해 다음 항목을 동의 화면에 명시해야 함:

1. **수집·이용 목적** (회원 식별, 서비스 제공)
2. **수집 항목** (이메일, OAuth providerId, 닉네임)
3. **보유·이용 기간** (회원 탈퇴 시까지)
4. **동의 거부 권리 + 거부 시 불이익** (가입 불가)

체크박스는 **사전 체크되어 있으면 안 됨**. 사용자가 직접 명시적으로 opt-in 해야 유효.

```
□ [필수] 개인정보 수집·이용에 동의합니다.   [전문보기]
□ [필수] 서비스 이용약관에 동의합니다.       [전문보기]

         [동의하고 계속하기]
```

필수 항목이 모두 체크된 경우에만 버튼 활성화 → `POST /user/privacy-policy/consent` 호출.

## 5. 약관 버전 갱신 시 운영 절차

1. 새 처리방침 페이지 게시
2. `application.yml` 의 `app.privacy-policy.current-version` 값 올림 (또는 `PRIVACY_POLICY_VERSION` 환경변수)
3. 배포 → 이후 모든 로그인/reissue 응답에서 기존 사용자도 `consentRequired=true` 로 응답됨
4. 프론트는 동일 분기 로직으로 자동 재동의 유도

별도 마이그레이션/배치 작업 불필요.
