#!/usr/bin/env bash
#
# k6 부하 테스트용 access token 300개 발급.
# 사전 조건: seed-k6-users.sql 로 k6user1~300@loadtest.local 유저 300명이 이미 생성돼 있어야 함.
#
# 사용:
#   BASE=https://auth.yogurtte.com bash scripts/issue-k6-tokens.sh
#   → tokens.jsonl 생성 (각 줄: {"userId":..,"username":"..","token":".."})
#
# 환경변수:
#   BASE   auth-service base URL (default: https://auth.yogurtte.com)
#   PW     로그인 비밀번호 (default: k6-test-pw!)
#   COUNT  발급할 유저 수 (default: 300)
#   SLEEP  요청 간 sleep 초 (default: 0.1)
#   OUT    출력 파일 (default: tokens.jsonl)

set -euo pipefail

BASE="${BASE:-https://auth.yogurtte.com}"
PW="${PW:-k6-test-pw!}"
COUNT="${COUNT:-300}"
SLEEP="${SLEEP:-0.1}"
OUT="${OUT:-tokens.jsonl}"

command -v jq >/dev/null || { echo "jq required" >&2; exit 1; }
command -v curl >/dev/null || { echo "curl required" >&2; exit 1; }

: > "$OUT"
ok=0
fail=0

for i in $(seq 1 "$COUNT"); do
    email="k6user${i}@loadtest.local"

    resp=$(curl -s -w "\n%{http_code}" -X POST "$BASE/api/login" \
        -H "Content-Type: application/json" \
        -d "{\"email\":\"${email}\",\"password\":\"${PW}\"}")
    code="${resp##*$'\n'}"
    body="${resp%$'\n'*}"

    if [[ "$code" != "200" ]]; then
        echo "[FAIL] ${email} http=${code} body=${body}" >&2
        fail=$((fail + 1))
        sleep "$SLEEP"
        continue
    fi

    token=$(echo "$body" | jq -r '.accessToken // empty')
    if [[ -z "$token" ]]; then
        echo "[FAIL] ${email} no accessToken in body: ${body}" >&2
        fail=$((fail + 1))
        sleep "$SLEEP"
        continue
    fi

    # JWT payload 에서 userId 추출 (base64url → base64 로 패딩 보정)
    payload_b64=$(echo "$token" | awk -F. '{print $2}')
    pad=$(( 4 - ${#payload_b64} % 4 ))
    [[ $pad -lt 4 ]] && payload_b64="${payload_b64}$(printf '=%.0s' $(seq 1 $pad))"
    payload=$(echo "$payload_b64" | tr '_-' '/+' | base64 -d 2>/dev/null || true)
    uid=$(echo "$payload" | jq -r '.userId // .sub // empty' 2>/dev/null || true)

    if [[ -z "$uid" ]]; then
        echo "[WARN] ${email} userId parse 실패 — token 은 저장" >&2
        uid="null"
    fi

    printf '{"userId":%s,"username":"%s","token":"%s"}\n' "$uid" "$email" "$token" >> "$OUT"
    ok=$((ok + 1))

    sleep "$SLEEP"
done

echo "---" >&2
echo "issued: ${ok} / failed: ${fail} / out: ${OUT}" >&2
