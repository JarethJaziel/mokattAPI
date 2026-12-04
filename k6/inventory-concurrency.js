import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.API_BASE_URL || 'http://127.0.0.1:8080';
const EMAIL = __ENV.MOKATTA_EMAIL || 'qa@mokatta.com';
const PASSWORD = __ENV.MOKATTA_PASSWORD || '';

export const options = {
  scenarios: {
    concurrent_subtract: {
      executor: 'per-vu-iterations',
      vus: 5,
      iterations: 1,
      maxDuration: '30s',
    },
  },
};

export function setup() {
  const loginRes = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ email: EMAIL, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } }
  );

  check(loginRes, {
    'setup login 200': (r) => r.status === 200,
  });

  const token = loginRes.json().accessToken;
  const name = `AUTO_K6_CONC_${Date.now()}`;

  const createRes = http.post(
    `${BASE_URL}/api/inventory`,
    JSON.stringify({
      name,
      unit: 'kg',
      quantity: 10.0,
      minStock: 2.0,
    }),
    {
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/json',
      },
    }
  );

  check(createRes, {
    'setup create ingredient 200/201': (r) => r.status === 200 || r.status === 201,
  });

  const created = createRes.json();
  console.log(`[SETUP] Insumo creado: id=${created.id}, name=${created.name}, quantity=${created.quantity}`);
  return { token, id: created.id, name: created.name };
}

export default function (data) {
  const res = http.patch(
    `${BASE_URL}/api/inventory/${data.id}/adjust`,
    JSON.stringify({ type: 'SUBTRACT', amount: 3.0 }),
    {
      headers: {
        Authorization: `Bearer ${data.token}`,
        'Content-Type': 'application/json',
      },
    }
  );

  console.log(`[VU ${__VU}] status=${res.status} body=${res.body}`);

  check(res, {
    'respuesta controlada (200 o 400)': (r) => r.status === 200 || r.status === 400,
    'sin error 500 de servidor': (r) => r.status < 500,
  });
}

export function teardown(data) {
  const headers = {
    Authorization: `Bearer ${data.token}`,
    'Content-Type': 'application/json',
  };

  const getRes = http.get(`${BASE_URL}/api/inventory/${data.id}`, { headers });
  if (getRes.status === 200) {
    const item = getRes.json();
    console.log(
      `[TEARDOWN CON-19/RP-03] Saldo final real para ${item.name} (${item.id}): quantity=${item.quantity}`
    );
  } else {
    console.log(`[TEARDOWN] Error al consultar insumo: status=${getRes.status}`);
  }

  const toggleRes = http.patch(`${BASE_URL}/api/inventory/${data.id}/toggle-active`, null, { headers });
  console.log(`[TEARDOWN] Desactivacion de insumo sintetico: status=${toggleRes.status}`);
}
