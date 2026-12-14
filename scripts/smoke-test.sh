#!/usr/bin/env bash
# End-to-end check of a running stack (docker compose, or anything else behind one URL).
#   ./scripts/smoke-test.sh                       # defaults to http://localhost:3000
#   ./scripts/smoke-test.sh http://localhost:3000
# Needs only bash, curl, grep and sed (works in Git Bash on Windows and on CI runners).
set -euo pipefail

BASE="${1:-http://localhost:3000}"
API="$BASE/api/v1"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@vaultbank.com}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-Admin@123}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

pass=0
ok()   { pass=$((pass + 1)); printf '  \033[32mok\033[0m   %s\n' "$1"; }
fail() { printf '  \033[31mFAIL\033[0m %s\n' "$1"; [ -f "$TMP/body" ] && head -c 600 "$TMP/body" && echo; exit 1; }

# call METHOD PATH [JSON] [extra curl args...] -> prints the HTTP status, body in $TMP/body, headers in $TMP/headers
call() {
  local method="$1" url="$2" data="${3:-}"; shift 3 || shift $#
  local args=(-s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' -X "$method" "$url" "$@")
  [ -n "$data" ] && args+=(-H 'Content-Type: application/json' --data "$data")
  curl "${args[@]}"
}
expect() { local want="$1" got="$2" what="$3"; [ "$got" = "$want" ] && ok "$what" || fail "$what (expected HTTP $want, got $got)"; }
json()   { sed -n "s/.*\"$1\":\"\{0,1\}\([^\",}]*\)\"\{0,1\}.*/\1/p" "$TMP/body" | head -1; }
uuid()   { cat /proc/sys/kernel/random/uuid 2>/dev/null || printf '%04x%04x-%04x-4%03x-a%03x-%04x%04x%04x\n' $RANDOM $RANDOM $RANDOM $((RANDOM%4096)) $((RANDOM%4096)) $RANDOM $RANDOM $RANDOM; }

echo "Smoke testing $BASE"

# ---- web tier ----
expect 200 "$(call GET "$BASE/healthz")" "nginx is up"
expect 200 "$(call GET "$BASE/")" "app shell is served"
grep -q '<div id="root">' "$TMP/body" || fail "index.html has no #root"
grep -qi '^content-security-policy:' "$TMP/headers" && ok "security headers are set" || fail "Content-Security-Policy header missing"
expect 200 "$(call GET "$BASE/loans/42")" "client-side routes fall back to index.html"

# ---- API through the proxy ----
expect 200 "$(call GET "$API/system/info")" "API is reachable through nginx"
expect 401 "$(call GET "$API/accounts")" "API rejects anonymous calls"
expect 200 "$(call GET "$BASE/v3/api-docs")" "OpenAPI document is served"
grep -q "\"url\":\"$BASE\"" "$TMP/body" && ok "Swagger server URL is the public URL (forwarded headers work)" \
  || fail "Swagger server URL is not $BASE"

expect 200 "$(call POST "$API/auth/login" "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$ADMIN_PASSWORD\"}")" "admin can log in"
ADMIN="Authorization: Bearer $(json accessToken)"

n=$(( $(date +%s) % 100000000 ))
phone="9$(printf '%09d' $n)"
pan="SMOKE$(printf '%04d' $((n % 10000)))Z"
expect 201 "$(call POST "$API/auth/register" "{\"fullName\":\"Smoke Test\",\"email\":\"smoke$n@example.com\",\"phone\":\"$phone\",\"pan\":\"$pan\",\"dateOfBirth\":\"1990-01-01\",\"monthlyIncome\":80000,\"password\":\"Str0ng@Pass\"}")" "a customer can register"
USER="Authorization: Bearer $(json accessToken)"

expect 201 "$(call POST "$API/accounts" '{"type":"SAVINGS"}' -H "$USER")" "the customer opens a savings account"
account_id=$(json id)

key=$(uuid)
expect 201 "$(call POST "$API/transactions/deposit" "{\"accountId\":$account_id,\"amount\":2500.00}" -H "$USER" -H "Idempotency-Key: $key")" "deposit succeeds"
expect 201 "$(call POST "$API/transactions/deposit" "{\"accountId\":$account_id,\"amount\":2500.00}" -H "$USER" -H "Idempotency-Key: $key")" "the same deposit retried with the same key"
grep -qi '^idempotent-replayed: *true' "$TMP/headers" && ok "...is replayed, not executed twice" || fail "retry was not marked Idempotent-Replayed"

expect 200 "$(call GET "$API/accounts/$account_id" "" -H "$USER")" "account can be read"
[ "$(json balance)" = "2500.00" ] || [ "$(json balance)" = "2500.0" ] && ok "balance is 2500.00 after the retry" || fail "balance is $(json balance), expected 2500.00"

expect 200 "$(call GET "$API/admin/stats" "" -H "$ADMIN")" "admin dashboard stats"
expect 403 "$(call GET "$API/admin/stats" "" -H "$USER")" "customers cannot reach admin APIs"

echo "All $pass checks passed."
