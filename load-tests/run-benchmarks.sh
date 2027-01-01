#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
DOCKER_NET="${DOCKER_NET:-settleflow_default}"
TARGET_URL="${TARGET_URL:-http://backend:8080}"

echo "=== SettleFlow k6 Benchmark Suite ==="
echo "Authenticating demo users (Aarav & Priya)..."

LOGIN_A=$(curl -sf -X POST "$BASE_URL/api/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"aarav@settleflow.dev","password":"password123"}')
TOKEN_A=$(echo "$LOGIN_A" | jq -r '.token')
USER_A=$(echo "$LOGIN_A" | jq -r '.user.id')

LOGIN_B=$(curl -sf -X POST "$BASE_URL/api/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"priya@settleflow.dev","password":"password123"}')
TOKEN_B=$(echo "$LOGIN_B" | jq -r '.token')
USER_B=$(echo "$LOGIN_B" | jq -r '.user.id')

GROUP_ID=$(curl -sf "$BASE_URL/api/groups" \
  -H "Authorization: Bearer $TOKEN_A" | jq -r '.[0].id')

# Warm the Redis cache once before benchmarking reads
curl -sf "$BASE_URL/api/groups/$GROUP_ID/debts" -H "Authorization: Bearer $TOKEN_A" > /dev/null

BAL_A_0=$(curl -sf "$BASE_URL/api/wallets/me" -H "Authorization: Bearer $TOKEN_A" | jq -r '.balancePaise')
INV_0=$(curl -sf "$BASE_URL/api/wallets/system/invariant" -H "Authorization: Bearer $TOKEN_A" | jq -r '.totalWalletBalancesPaise')

echo ""
echo "--- 1) Idempotency Storm (100 VUs, SAME Idempotency-Key) ---"
IDEM_KEY="k6-storm-$(date +%s)"
docker run --rm --network "$DOCKER_NET" -v "$(pwd):/scripts" \
  -e "BASE_URL=$TARGET_URL" \
  -e "TOKEN=$TOKEN_A" \
  -e "TO_USER_ID=$USER_B" \
  -e "IDEM_KEY=$IDEM_KEY" \
  grafana/k6 run --quiet /scripts/idempotency-storm.js

BAL_A_1=$(curl -sf "$BASE_URL/api/wallets/me" -H "Authorization: Bearer $TOKEN_A" | jq -r '.balancePaise')
DELTA_STORM=$((BAL_A_1 - BAL_A_0))
echo "Balance delta after 100 identical requests: $DELTA_STORM paise (expected: -5000 paise)"

echo ""
echo "--- 2) Opposing Concurrent Transfers (100 VUs, 50 A->B + 50 B->A) ---"
docker run --rm --network "$DOCKER_NET" -v "$(pwd):/scripts" \
  -e "BASE_URL=$TARGET_URL" \
  -e "TOKEN_A=$TOKEN_A" \
  -e "TOKEN_B=$TOKEN_B" \
  -e "USER_A=$USER_A" \
  -e "USER_B=$USER_B" \
  -e "RUN_ID=$(date +%s)" \
  grafana/k6 run --quiet /scripts/concurrent-transfers.js

INV_2=$(curl -sf "$BASE_URL/api/wallets/system/invariant" -H "Authorization: Bearer $TOKEN_A" | jq -r '.totalWalletBalancesPaise')
echo "System wallet sum before: $INV_0 paise | after: $INV_2 paise (expected delta: 0)"

echo ""
echo "--- 3) Redis Cache-Aside Benchmark (50 VUs, 10s) ---"
docker run --rm --network "$DOCKER_NET" -v "$(pwd):/scripts" \
  -e "BASE_URL=$TARGET_URL" \
  -e "TOKEN=$TOKEN_A" \
  -e "GROUP_ID=$GROUP_ID" \
  grafana/k6 run --quiet /scripts/read-cache-benchmark.js

echo ""
echo "All k6 benchmarks completed!"
