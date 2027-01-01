import http from 'k6/http';
import { check } from 'k6';

/**
 * Scenario 2: Opposing Concurrent Transfers (Deadlock & Race Condition Proof)
 * 100 concurrent VUs alternate A -> B and B -> A transfers with unique Idempotency-Keys.
 * Expected result: 0 deadlocks, 0 HTTP 5xx, exact total money conservation across wallets.
 */
export const options = {
  scenarios: {
    opposing_transfers: {
      executor: 'per-vu-iterations',
      vus: 100,
      iterations: 1,
      maxDuration: '45s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const TOKEN_A = __ENV.TOKEN_A;
const TOKEN_B = __ENV.TOKEN_B;
const USER_A = __ENV.USER_A;
const USER_B = __ENV.USER_B;
const RUN_ID = __ENV.RUN_ID || String(Date.now());

export default function () {
  const isForward = __VU % 2 === 0;
  const token = isForward ? TOKEN_A : TOKEN_B;
  const toUserId = isForward ? USER_B : USER_A;

  const payload = JSON.stringify({
    toUserId,
    amountPaise: 100,
    description: `k6 opposing ${isForward ? 'A->B' : 'B->A'} VU#${__VU}`,
  });

  const res = http.post(`${BASE_URL}/api/wallets/transfer`, payload, {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
      'Idempotency-Key': `k6-opp-${RUN_ID}-${__VU}-${__ITER}`,
    },
  });

  check(res, {
    'status is 200': (r) => r.status === 200,
    'not replayed': (r) => r.headers['X-Idempotency-Replay'] === 'false',
  });
}
