import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.API_BASE_URL || 'http://127.0.0.1:8080';
const EMAIL = __ENV.MOKATTA_EMAIL || 'qa@mokatta.com';
const PASSWORD = __ENV.MOKATTA_PASSWORD || '';

export const options = {
  stages: [
    { duration: '5s', target: 5 },
    { duration: '15s', target: 10 },
    { duration: '5s', target: 0 },
  ],
  thresholds: {
    http_req_duration: ['p(95)<2000'],
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const loginRes = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ email: EMAIL, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } }
  );

  check(loginRes, {
    'setup login status 200': (r) => r.status === 200,
  });

  const token = loginRes.json().accessToken;
  const headers = {
    Authorization: `Bearer ${token}`,
    'Content-Type': 'application/json',
  };

  let createdId = null;
  const existing = http.get(`${BASE_URL}/api/inventory`, { headers });
  if (existing.status === 200 && Array.isArray(existing.json()) && existing.json().length === 0) {
    const seedRes = http.post(
      `${BASE_URL}/api/inventory`,
      JSON.stringify({
        name: `AUTO_K6_LOAD_${Date.now()}`,
        unit: 'kg',
        quantity: 12.0,
        minStock: 2.0,
      }),
      { headers }
    );
    if (seedRes.status === 200 || seedRes.status === 201) {
      createdId = seedRes.json().id;
    }
  }

  return { token, createdId };
}

export default function (data) {
  const headers = {
    Authorization: `Bearer ${data.token}`,
    'Content-Type': 'application/json',
  };

  const invRes = http.get(`${BASE_URL}/api/inventory`, { headers });
  check(invRes, {
    'GET /api/inventory 200': (r) => r.status === 200,
  });

  const lowRes = http.get(`${BASE_URL}/api/inventory/low-stock`, { headers });
  check(lowRes, {
    'GET /api/inventory/low-stock 200': (r) => r.status === 200,
  });

  const prodRes = http.get(`${BASE_URL}/api/products`, { headers });
  check(prodRes, {
    'GET /api/products 200': (r) => r.status === 200,
  });

  sleep(0.5);
}

export function teardown(data) {
  if (!data?.createdId) return;
  http.patch(`${BASE_URL}/api/inventory/${data.createdId}/toggle-active`, null, {
    headers: {
      Authorization: `Bearer ${data.token}`,
      'Content-Type': 'application/json',
    },
  });
}
