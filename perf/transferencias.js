// Prueba de carga de POST /v1/transferencias: 200 solicitudes/s sostenidas (= los 12.000/min del pico de quincena).
//   Uso: ./perf/medir.sh        (arranca el backend con el perfil "perf" y ejecuta este script)
// Cada iteración usa un cliente sintético (500, creados por db/perf/V3) y una Idempotency-Key nueva, como el tráfico real:
// miles de clientes distintos, cada uno con su propio tope. Montos de 1.000,00 para no agotar el tope.
import http from 'k6/http';
import { check } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    calentamiento: { executor: 'constant-arrival-rate', rate: 50, timeUnit: '1s', duration: '15s', preAllocatedVUs: 50, maxVUs: 200, exec: 'transferir' },
    sostenido: { executor: 'constant-arrival-rate', rate: 200, timeUnit: '1s', duration: '60s', startTime: '20s', preAllocatedVUs: 100, maxVUs: 400, exec: 'transferir' },
  },
  thresholds: {
    'http_req_duration{scenario:sostenido}': ['p(95)<=300'],
    'http_req_failed{scenario:sostenido}': ['rate==0'],
    'checks{scenario:sostenido}': ['rate==1'],
  },
};

export function transferir() {
  const n = 1 + Math.floor(Math.random() * 500);
  const sufijo = String(n).padStart(4, '0');
  const res = http.post(
    `${BASE}/v1/transferencias`,
    JSON.stringify({ cuentaOrigen: 'AH-55120034', cuentaInscritaId: `CI-P${sufijo}`, monto: '1000.00', descripcion: 'Carga' }),
    { headers: { 'Content-Type': 'application/json', 'X-Cliente-Id': `C-P${sufijo}`, 'Idempotency-Key': uuidv4() } },
  );
  check(res, { 'respondió 201': (r) => r.status === 201 });
}
