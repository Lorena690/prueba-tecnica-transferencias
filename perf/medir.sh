#!/usr/bin/env bash
# Mide POST /v1/transferencias a 200 req/s. Requiere k6 (brew install k6) y Postgres en localhost:5432.
set -euo pipefail
cd "$(dirname "$0")/.."
PSQL="${PSQL:-/Applications/Postgres.app/Contents/Versions/latest/bin/psql}"

# Base limpia en cada medición, para resultados comparables.
"$PSQL" -h localhost -d postgres -qc "DROP DATABASE IF EXISTS transferencias_perf" -c "CREATE DATABASE transferencias_perf"

(cd backend && ./mvnw -q spring-boot:run -Dspring-boot.run.profiles=perf > ../perf/backend.log 2>&1) &
PID=$!
trap 'pkill -P $PID 2>/dev/null || true; pkill -f "TransferenciasApplication" 2>/dev/null || true' EXIT

echo "Esperando al backend…"
for _ in $(seq 1 120); do
  curl -s -o /dev/null http://localhost:8080/v1/cuentas-inscritas -H 'X-Cliente-Id: C-P0001' && break
  sleep 1
done
k6 run perf/transferencias.js | tee perf/ultimo-resultado.txt
"$PSQL" -h localhost -d transferencias_perf -Atc "select 'transferencias creadas (sin la semilla): ' || (count(*) - 4) from transferencia"
