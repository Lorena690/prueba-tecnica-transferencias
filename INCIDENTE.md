# Incidente: transferencias duplicadas de la quincena (16 de marzo de 2026)

**Fuente:** registro de 30 líneas del servicio antiguo `transferencias-v3.4` (las referencias `L01`…`L30` son los números de línea). Horas en UTC; Colombia es UTC−5, así que 17:00Z son las 12:00 locales, dentro de la franja pico 11:00–13:00. El 15 de marzo de 2026 fue domingo: la quincena se pagó el lunes 16.

## Resumen

37 clientes reclamaron una transferencia duplicada (L28). **La causa raíz está en el servidor**: la idempotencia se guardaba en una memoria de **10.000 claves con política LRU** (L01). Con el tráfico de quincena (≈12.000 transferencias por minuto) una clave sobrevivía unos **50 segundos**; el cliente reintentaba pasado ese tiempo con **la misma clave** y el servidor ya no la recordaba, así que creaba una segunda transferencia. **El cliente web se comportó correctamente.** La hipótesis inicial de Canales (L29) es falsa.

## Línea de tiempo

| Hora (UTC) | Qué pasó | Líneas |
|---|---|---|
| 03-13 16:58 | Arranca v3.4 con **1 instancia** y almacén de idempotencia **en memoria, 10.000 claves, LRU** | L01 |
| 03-16 16:55 | El tráfico sube de ≈300 a 4.870 tx/min | L03, L04 |
| 17:00 | Pico: 11.840 tx/min (**40 veces lo normal**). p95 2,3 s, p99 9,4 s, primeros 5xx | L05 |
| 17:00:12 | Pool de BD al 96 % (48/50) y esperando; a las 17:04 al 100 % | L06, L20 |
| 17:01–17:08 | Tres clientes agotan el tiempo de espera (8 s) aunque el servidor sí terminó la operación | L07/L09, L16/L17, L22/L23 |
| 17:00–17:12 | Franja de las 37 reclamaciones | L28 |
| 17:10 → 17:30 | El tráfico baja (6.200 → 820 tx/min) y todo se normaliza | L26, L27 |
| 18:20 | La conciliación encuentra **37 pares** con misma clave, mismo cliente y mismo monto | L30 |

## Qué le pasó a tres clientes (la evidencia)

Los tres casos son el mismo experimento con distinto tiempo de espera entre el primer intento y el reintento:

| Cliente | 1.er intento | El cliente se rinde | Reintento (misma clave) | Tiempo desde que el servidor creó la transferencia | Resultado |
|---|---|---|---|---|---|
| **C-3310** | L16–L17: 201, T-562010, 8.890 ms | 8 s | L18 → **L19: 200 `repetida=si`, T-562010, 12 ms** | **5 s** | ✅ Idempotencia funcionó: la clave seguía en memoria |
| **C-2087** | L07–L09: 201, T-558201, 9.180 ms | 8 s | L12 → **L13: 201, T-559874** | **65 s** | ❌ **DUPLICADO**: la clave ya había sido expulsada |
| **C-4471** | L22–L23: 201, T-571300, 8.420 ms | 8 s | L24 → **L25: 422 `TOPE_EXCEDIDO`, disponible 1.000.000,00** | **105 s** | ❌ Clave expulsada; **no se duplicó solo por casualidad**: el tope diario (3 M) frenó el segundo intento de 2 M |

C-3310 es la prueba de contraste: mismo servidor, mismo cliente web, misma carga; la única diferencia es el tiempo. Hasta ~50 s la clave existe; después no.

**Cálculo de la ventana:** el almacén guarda 10.000 claves y llegan ≈11.840–12.000 transacciones por minuto, cada una con su clave. `10.000 ÷ 12.000 × 60 s ≈ 50 s` hasta que una clave es expulsada. En un día normal (≈300 tx/min) la misma capacidad dura `10.000 ÷ 300 ≈ 33 minutos`, por eso el defecto **nunca se vio fuera de la quincena**.

## Hipótesis descartadas

| # | Hipótesis | Veredicto | Con qué líneas |
|---|---|---|---|
| H1 | **"El cliente web genera una clave nueva en cada reintento"** (la hipótesis inicial de Canales) | ❌ **Descartada** | En los tres casos el reintento lleva **la misma clave**: `7f3a91c2` (L07 y L12), `b2e044d1` (L16 y L18), `c9d80a17` (L22 y L24). Además la conciliación habla de **pares con la misma clave** (L30): si el cliente generara claves nuevas no habría pares con clave repetida. Y C-3310 (L19) demuestra que el servidor reconoce la clave reenviada. |
| H2 | Errores 5xx del servidor provocaron reintentos y duplicados | ❌ Descartada como causa | Los 5xx son 3–7 por muestra (L05, L15, L21) y 0 en el resto; las tres transferencias de los casos respondieron **201** (L09, L17, L23), no 5xx. Los clientes no fallaron por un error del servidor: se rindieron por **tiempo de espera**. |
| H3 | Dos solicitudes con la misma clave llegaron a la vez y se pisaron (condición de carrera) | ❌ Descartada | El 2.º intento llegó **65 s** (L09→L12) y **105 s** (L23→L24) después de que el 1.º terminara: no hubo concurrencia. (Esa carrera podría existir en el servicio antiguo, pero no explica estos casos.) |
| H4 | Varias instancias sin almacén compartido | ❌ Descartada | `instancias=1` (L01). El almacén era local, pero había una sola instancia. *Escalar a más instancias habría empeorado el problema.* |
| H5 | Pausa del recolector de basura | ❌ Descartada | 140 ms (L11) frente a esperas de 8.000–9.000 ms. Irrelevante. |
| H6 | Bloqueo de la fuente tipográfica por la CSP | ❌ Descartada como causa | L10 es un aviso del navegador sobre `inter.woff2`: afecta la tipografía, no las solicitudes. (Hallazgo aparte: hay una URL de CDN de fuentes fuera de la política; el corte nuevo usa fuentes del sistema.) |
| H7 | El tiempo de espera de 8 s del cliente es demasiado corto | ⚠️ **Factor, no causa** | Hizo que el cliente se rindiera, pero rendirse y reintentar es el comportamiento *correcto* si el servidor es idempotente. |

## Causa raíz

- **Capa:** **servidor / persistencia** (almacén de idempotencia).
- **Defecto:** la garantía "una clave produce como máximo una transferencia" dependía de un **caché en memoria con capacidad fija (10.000) y expulsión LRU**. Un caché solo es una optimización: no puede ser la fuente de verdad de un contrato que promete protección durante 24 horas. La capacidad fija convierte la ventana de protección en `capacidad ÷ tráfico`: 33 min con tráfico normal, **50 s en quincena**, y **cero** tras cada reinicio (se pierde la memoria).
- **Por qué es esa capa y no el cliente:** el cliente cumplió el contrato (misma clave en el reintento, L12/L18/L24). El servidor fue el único que olvidó.

## Factores que contribuyeron

1. **Pico 40 veces mayor** (296 → 11.840 tx/min, L03→L05) frente a una capacidad dimensionada para el día normal.
2. **Saturación del pool de BD** (48/50 y 50/50, L06, L20) que llevó la latencia a 9 s (p99 9.400 ms, L05), por encima del tiempo de espera del cliente (8 s, L07). El servidor **terminó** las operaciones (L09, L17, L23) cuando el cliente ya había renunciado: es la receta de un resultado desconocido para el cliente.
3. **Mensaje que afirma un fallo que no se sabía** (L08: *"No pudimos completar la transferencia. Intenta de nuevo."*). Invita a reintentar creyendo que no pasó nada. Lo correcto es decir *"no pudimos confirmar"*.
4. **Una sola instancia** (L01) y memoria volátil: sin redundancia ni persistencia.
5. **Métrica de alarma ignorada:** `idem_claves=10000` aparece **en todas las muestras** (L02–L27), también un día normal: el almacén estaba **siempre lleno**, señal visible de que ya estaba expulsando claves. Nadie alertó. (Nota: marcar 10.000 claves solo 2 minutos después del arranque, L01→L02, con ≈318 tx/min, no cuadra con el tráfico; probablemente la métrica reporta la capacidad y no las claves vivas. Sea como sea, no era un indicador útil.)
6. **El tope diario enmascaró parte del problema** (L25): lo que debió ser una repetición reconocida (200) se evaluó como una transferencia nueva y solo se frenó por el tope. Con un tope mayor o un monto menor, C-4471 también se habría duplicado.
7. **Detección tardía:** el problema se conoció por las reclamaciones de clientes (L28, 18:15) y se confirmó con conciliación (L30, 18:20), más de una hora después, no por monitoreo.

## Cómo lo evita el corte nuevo

| Defecto del servicio antiguo | Qué hace el corte nuevo | Dónde se ve / se prueba |
|---|---|---|
| Idempotencia en memoria con capacidad fija | La clave se guarda **en la misma fila de la transferencia**, en Postgres, con `UNIQUE (cliente_id, clave_idempotencia)`. Sin capacidad máxima, sin expulsión, sobrevive a reinicios y la comparten todas las instancias. | `V1__esquema.sql`. Prueba **`sinExpulsion`**: tras insertar 10.500 transferencias de otros, repetir la clave original sigue devolviendo 200. |
| Carrera entre solicitudes simultáneas (comprobar-y-luego-insertar) | Candado de transacción por cliente (`pg_advisory_xact_lock`) y la restricción única como red de seguridad. | Prueba **`mismaClaveEnParalelo`**: 20 solicitudes simultáneas → exactamente 1 creada. Comprobado que **falla si se quita el candado**. |
| Un reintento tardío se evaluaba como solicitud nueva (L25) | La repetición se resuelve **antes** que las reglas: devuelve el 200 original aunque hoy el tope esté agotado. | Prueba **`repeticionConTopeAgotado`** (el caso exacto de L25). |
| Misma clave con otro cuerpo | Se compara una huella SHA-256 del cuerpo; si difiere, **422 `CLAVE_REUTILIZADA`** y no se crea nada. | `claveReutilizada`. |
| Mensaje que afirma un fallo | *"No pudimos confirmar tu transferencia… no se cobrará dos veces"* y se bloquea el formulario. | Prueba del componente "no afirma que falló". |
| Reintento con clave distinta | El cliente **reutiliza** la clave de la intención y solo la renueva tras un éxito o si el cliente cambia los datos. | Prueba "reintenta con la MISMA clave". |
| Latencia de 9 s por pool saturado | `connection-timeout` de 2 s: ante saturación se responde un error rápido (que el cliente trata como *incierto* y reintenta con seguridad) en vez de acumular esperas de 9 s. Medido: p95 de 6,9 ms a 200 req/s. | `application.properties`, `perf/resultado-referencia.txt`. |

## Lo que sigue pendiente (no resuelto por este corte)

- **Alertas** sobre p99, saturación del pool y proporción de respuestas `Idempotent-Replayed: true` (un aumento súbito es una señal temprana de este mismo patrón). Ver `RIESGOS.md` R-02 y R-12.
- **Conciliación automática** de pares con misma clave/cliente/monto, para detectar en minutos y no en horas.
- Para las 37 transferencias ya duplicadas: revertir la segunda de cada par es un proceso de operaciones fuera de este corte.
