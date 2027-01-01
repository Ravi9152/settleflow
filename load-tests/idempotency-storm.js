import http from 'k6/http';
import { check } from 'k6';

/**
 * Scenario 1: Idempotency Storm (Double-Click Protection Under Heavy Load)
 * 100 concurrent virtual users fire the EXACT SAME Idempotency-Key simultaneously.
 * Expected result: HTTP 200 for all, EXACTLY 1 fresh debit, 99 idempotent replays.
 */
export const options = {
  scenarios: {
    idempotency_storm: {
      executor: 'per-vu-iterations',
      vus: 100,
      iterations: 1,
      maxDuration: '30s',
    },
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const TOKEN = __ENV.TOKEN;
const TO_USER_ID = __ENV.TO_USER_ID;
const SHARED_KEY = __ENV.IDEM_KEY || `k6-storm-${Date.now()}`;

export default function () {
  const payload = JSON.stringify({
    toUserId: TO_USER_ID,
    amountPaise: 5000,
    description: 'k6 Idempotency Storm Test',
  });

  const params = {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${TOKEN}`,
      'Idempotency-Key': SHARED_KEY,
    },
  };

  const res = http.post(`${BASE_URL}/api/wallets/transfer`, payload, params);
  check(res, {
    'status is 200': (r) => r.status === 200,
    'has transactionId': (r) => Boolean(r.json('transactionId')),
  });
}
