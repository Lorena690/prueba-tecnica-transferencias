#!/usr/bin/env bash
# UN SOLO COMANDO: pruebas del servidor + pruebas del cliente + accesibilidad.
# La medición de rendimiento es aparte (./perf/medir.sh) porque dura ~80 s.
set -euo pipefail
cd "$(dirname "$0")"
PSQL="${PSQL:-/Applications/Postgres.app/Contents/Versions/latest/bin/psql}"

echo "▶ Base de datos de pruebas (limpia)"
"$PSQL" -h localhost -d postgres -qc "DROP DATABASE IF EXISTS transferencias_test" -c "CREATE DATABASE transferencias_test"

echo "▶ Servidor (JUnit + Postgres real)"
(cd backend && ./mvnw -q test)

[ -d frontend/node_modules ] || (cd frontend && npm ci)
echo "▶ Cliente (Vitest)"
(cd frontend && npm run test:unit)

echo "▶ Accesibilidad WCAG 2.2 AA (axe + Playwright, requiere Google Chrome)"
(cd frontend && npm run test:a11y)

echo "✔ Todo en verde"
