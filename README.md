# Banco Cordillera — Transferencias a cuentas inscritas (corte vertical)

Servicio **Spring Boot 4 / Java 21 + PostgreSQL** y pantalla **Angular 22** para transferir a cuentas inscritas, con idempotencia durable, tope diario en hora de Colombia y accesibilidad WCAG 2.2 AA.

| Documento | Contenido |
|---|---|
| [`DECISIONES.md`](DECISIONES.md) | Horas, supuestos y **cada decisión** con alternativas, trade-offs y qué probé / qué no |
| [`INCIDENTE.md`](INCIDENTE.md) | Análisis de las 37 transferencias duplicadas: causa raíz, hipótesis descartadas, cómo se evita |
| [`RIESGOS.md`](RIESGOS.md) | Riesgos técnicos con probabilidad, impacto y mitigación |
| [`GUIA-EXTENSION.md`](GUIA-EXTENSION.md) | Paso a paso para agregar una regla nueva (ejemplo: cuenta inscrita hace < 24 h) |

## Requisitos

| Herramienta | Versión probada | Para qué |
|---|---|---|
| JDK | 21 o superior (probado con 24) | Servidor (el Maven Wrapper `./mvnw` viene incluido) |
| PostgreSQL | 15 (Postgres.app) en `localhost:5432`, sin contraseña para tu usuario | Datos y pruebas |
| Node.js | 22 | Cliente |
| Google Chrome | actual | Solo para la revisión de accesibilidad |
| k6 | 2.x (`brew install k6`) | Solo para la medición de rendimiento |

Si tu Postgres usa otro usuario/contraseña/puerto: variables `DB_USER`, `DB_PASSWORD`, `DB_URL` (servidor) y `DB_URL_TEST` (pruebas). Si no tienes Postgres.app, define `PSQL` con la ruta de tu `psql`.

## Instalar (una vez)

```bash
# 1. Bases de datos vacías (la de pruebas y la de perf las crean los scripts de abajo)
psql -h localhost -d postgres -c "CREATE DATABASE transferencias"

# 2. Dependencias del cliente
cd frontend && npm ci && cd ..
```

## Ejecutar

```bash
# Terminal 1 — servidor en http://localhost:8080
#   Al arrancar, Flyway crea el esquema y carga la SEMILLA (cuentas y transferencias de la sección 4.1): un solo comando.
cd backend && ./mvnw spring-boot:run

# Terminal 2 — pantalla en http://localhost:4200 (el proxy reenvía /v1 al servidor)
cd frontend && npm start
```

El primer arranque puede tardar (descarga de dependencias y migraciones). El cliente simulado es **C-1001** (`frontend/src/app/core/sesion.ts`).

> **Nota sobre las fechas:** la semilla es de marzo de 2026. Con el reloj real (hoy) el tope disponible de C-1001 es 3.000.000,00 porque las transferencias semilla no son "de hoy". Las pruebas fijan el reloj en `2026-03-10T15:00:00Z`, donde el tope disponible es 500.000,00 como en el contrato.

Prueba rápida de la API:

```bash
curl -s localhost:8080/v1/cuentas-inscritas -H 'X-Cliente-Id: C-1001'

K=$(uuidgen)   # la MISMA clave dos veces: la 2.ª devuelve 200 con la respuesta original, sin crear otra
for i in 1 2; do curl -si localhost:8080/v1/transferencias -H 'X-Cliente-Id: C-1001' -H "Idempotency-Key: $K" \
  -H 'Content-Type: application/json' \
  -d '{"cuentaOrigen":"AH-55120034","cuentaInscritaId":"CI-01","monto":"250000.50","descripcion":"Arriendo marzo"}' | grep -E "HTTP|Idempotent|id"; done
```

## Probar — un solo comando

```bash
./test-all.sh
```

Recrea la base `transferencias_test` y ejecuta, en orden:

1. **Servidor** (`./mvnw test`): 50 pruebas de integración contra Postgres real — reglas de negocio, bordes del día de tope, idempotencia, **concurrencia** y no exposición del número de cuenta.
2. **Cliente** (`npm run test:unit`): 66 pruebas (Vitest) — analizador de montos y todos los estados de la pantalla.
3. **Accesibilidad** (`npm run test:a11y`): 15 pruebas con **axe-core + Playwright** sobre Chrome — WCAG 2.2 AA en 9 estados, reflow a 320 px, teclado, foco y áreas táctiles.

Por separado: `cd backend && ./mvnw test` · `cd frontend && npm run test:unit` · `cd frontend && npm run test:a11y`.

## Medir el rendimiento

```bash
./perf/medir.sh      # ~80 s. Levanta el servidor con el perfil "perf" (500 clientes sintéticos) y corre k6
```

200 solicitudes/s sostenidas durante 60 s, con una `Idempotency-Key` distinta en cada una. Resultado de referencia (Apple M1 Pro; servicio, Postgres y k6 en la misma máquina): **p95 = 6,9 ms, 0 errores, 12.752 de 12.752 respondieron 201** (`perf/resultado-referencia.txt`). La extrapolación y sus límites están en `DECISIONES.md` (D-21).

## API (resumen)

| Método y ruta | Encabezados | Respuestas |
|---|---|---|
| `GET /v1/cuentas-inscritas` | `X-Cliente-Id` | `200` cuentas (número **enmascarado**) y `topeDisponible` · `401` |
| `POST /v1/transferencias` | `X-Cliente-Id`, `Idempotency-Key` (UUID) | `201` creada · `200` repetición (misma respuesta, `Idempotent-Replayed: true`) · `400` datos inválidos · `401` · `404` cuenta inexistente o de otro cliente · `409` cuenta bloqueada · `422` tope excedido (`TOPE_EXCEDIDO`) o clave reutilizada con otro cuerpo (`CLAVE_REUTILIZADA`) |

Todos los errores tienen la forma `{ "codigo", "mensaje", "errores": [{"campo","motivo"}], "topeDisponible" }`.

## Estructura

```
backend/   Spring Boot: web (HTTP/DTO) → service (reglas, transacción) → domain (entidades, repositorios)
           src/main/resources/db/migration   esquema (V1) y semilla (V2) con Flyway
frontend/  Angular: core/ (montos, validadores, API) y nueva-transferencia/ (la pantalla)
           e2e/  revisión de accesibilidad
perf/      prueba de carga con k6
test-all.sh
```

## Seguridad y datos sensibles, en una línea

El número completo de una cuenta inscrita **no existe en ningún DTO**: API, mensajes de error, logs y pantalla muestran solo los últimos 4 dígitos; el cliente no guarda nada en `localStorage`/`sessionStorage`; ningún monto pasa por `float`/`double` (`BigDecimal`/`NUMERIC` en el servidor, texto y `BigInt` en el cliente).
