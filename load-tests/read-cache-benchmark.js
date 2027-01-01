import http from 'k6/http';
import { check } from 'k6';

/**
 * Scenario 3: Redis Cache-Aside Read Benchmark (Min-Cash-Flow Debt Graph)
 * 50 VUs hammer GET /api/groups/{groupId}/debts for 10s to verify Redis HIT rate & low p95 latency.
 */
export const options = {
  vus: 50,
  duration: '10s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const TOKEN = __ENV.TOKEN;
const GROUP_ID = __ENV.GROUP_ID;

export default function () {
  const res = http.get(`${BASE_URL}/api/groups/${GROUP_ID}/debts`, {
    headers: { Authorization: `Bearer ${TOKEN}` },
  });
  check(res, {
    'status is 200': (r) => r.status === 200,
    'cache HIT': (r) => r.headers['X-Cache'] === 'HIT',
  });
}
