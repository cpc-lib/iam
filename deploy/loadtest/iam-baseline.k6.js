/**
 * Enterprise IAM Performance Baseline Load Test (k6) — DEF-014
 *
 * Usage:
 *   k6 run -e BASE_URL=http://localhost:8080 -e TENANT_ID=10001 -e USER_ID=100001 \
 *          -e ACCESS_TOKEN=<jwt> deploy/loadtest/iam-baseline.k6.js
 */
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';

const authzLatency = new Trend('iam_authz_decision_ms');
const workflowInboxLatency = new Trend('iam_workflow_inbox_ms');

export const options = {
  scenarios: {
    authz_decision_baseline: {
      executor: 'constant-vus',
      vus: Number(__ENV.AUTHZ_VUS || 20),
      duration: __ENV.DURATION || '30s',
      exec: 'authzDecisionScenario',
    },
    workflow_inbox_baseline: {
      executor: 'constant-vus',
      vus: Number(__ENV.WF_VUS || 10),
      duration: __ENV.DURATION || '30s',
      exec: 'workflowInboxScenario',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    iam_authz_decision_ms: ['p(95)<30', 'p(99)<80'],
    iam_workflow_inbox_ms: ['p(95)<100', 'p(99)<200'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const AUTHZ_INTERNAL_URL = __ENV.AUTHZ_INTERNAL_URL || 'http://localhost:8084';
const TENANT_ID = __ENV.TENANT_ID || '10001';
const USER_ID = __ENV.USER_ID || '100001';
const ACCESS_TOKEN = __ENV.ACCESS_TOKEN || '';

function commonHeaders() {
  const headers = {
    'Content-Type': 'application/json',
    'X-Tenant-Id': TENANT_ID,
  };
  if (ACCESS_TOKEN) {
    headers['Authorization'] = `Bearer ${ACCESS_TOKEN}`;
  }
  return headers;
}

export function authzDecisionScenario() {
  const payload = JSON.stringify({
    tenantId: TENANT_ID,
    subjectId: USER_ID,
    resourceType: 'FILE',
    resourceId: '1001',
    action: 'READ',
    context: { teamIds: [] },
  });

  const res = http.post(`${AUTHZ_INTERNAL_URL}/internal/v1/authorization/check`, payload, {
    headers: commonHeaders(),
  });
  authzLatency.add(res.timings.duration);
  check(res, {
    'authz status is 200 or 403': (r) => r.status === 200 || r.status === 403,
  });
  sleep(0.05);
}

export function workflowInboxScenario() {
  const res = http.get(
    `${BASE_URL}/api/v1/workflow/tasks/pending?tenantId=${TENANT_ID}&userId=${USER_ID}`,
    { headers: commonHeaders() },
  );
  workflowInboxLatency.add(res.timings.duration);
  check(res, {
    'workflow inbox status is 200': (r) => r.status === 200,
    'workflow inbox envelope success': (r) => {
      try {
        return JSON.parse(r.body).success === true;
      } catch (_) {
        return false;
      }
    },
  });
  sleep(0.1);
}
