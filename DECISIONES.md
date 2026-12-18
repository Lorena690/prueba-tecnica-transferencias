# Registro de decisiones — DS-FS-20261119-t3ar

Inicio: **16:45** (21:45 UTC) · Fin de la Parte 1: **16:51** (21:51 UTC) · Fin: **17:11** (22:11 UTC) — horas de Colombia, 18-dic-2026.

> **Sobre los tiempos.** El reloj corrió de verdad entre esas horas (los commits y la medición de carga lo respaldan), pero el ritmo es el de trabajar **con un asistente de IA** que escribe el código; no es el de escribirlo a mano. Antes de la hora de inicio solo se revisó qué había instalado (Java 24, Node 22, Postgres.app). Por eso no hay nada "que faltó por tiempo"; lo que dejé fuera lo dejé a propósito y está en la sección final. Todo lo entregado lo puedo recorrer y explicar sin asistencia.

## Supuestos

| # | Supuesto | Por qué lo asumí | Qué cambiaría si es falso |
|---|---|---|---|
| S-01 | Sin `X-Cliente-Id` (o con un formato distinto de `C-<dígitos>`) responde **401**. | El contrato no define el caso; sin identidad no hay autorización posible, y 401 es lo estándar. | Si la pasarela garantiza el encabezado, el 401 nunca ocurre; se deja como defensa. |
| S-02 | Misma `Idempotency-Key` con **otro cuerpo** → **422 `CLAVE_REUTILIZADA`** y no se crea nada. | El contrato solo define "mismo cuerpo". Devolver la respuesta vieja a una solicitud distinta escondería un error del cliente. | Si el banco prefiere 409, se cambia el status en un solo lugar (`TransferenciaService`). |
| S-03 | `cuentaOrigen` solo se valida por **formato** (`^[A-Z]{2}-[0-9]{8}$`); no hay tabla de cuentas de origen, así que no se comprueba que sea del cliente. | El enunciado limita el corte a 2 entidades y dice que el saldo lo valida el núcleo en la compensación. | Habría que consultar al servicio de cuentas antes de aceptar (RIESGOS R-03). |
| S-04 | Monto bajo el mínimo (< 1.000,00) → **400** (dato inválido), no 422. | Es una regla sobre el dato en sí, no sobre el estado del cliente (como sí lo es el tope). | Si negocio lo quiere como 422, se mueve la validación del DTO a una `ReglaTransferencia`. |
| S-05 | El tope se mide por la `creada_en` de la transferencia, con día de tope en `America/Bogota` y ventana `[00:00:00, 24:00:00)`. | El glosario define el día de tope en hora oficial UTC−5 sin horario de verano. | Si el tope fuera por fecha de aplicación (compensación), se cambiaría la columna usada en la suma. |
| S-06 | La primera solicitud responde **201**; una repetición responde **200** con la respuesta original y el encabezado `Idempotent-Replayed: true`. | El contrato dice "devuelve la respuesta original"; el log del incidente (L17 vs. L19) usa 201 y 200 así. | Si el cliente espera siempre 201, se cambia en el controlador. |
| S-07 | La clave se protege **mientras exista la fila** (≥ 24 h), no solo 24 h. | Más estricto que el requisito y sin costo: la clave está en la misma fila de la transferencia. | Si se purga la tabla, hay que documentar que la ventana es "al menos 24 h" (R-11). |
| S-08 | Descripción: letras Unicode (tildes, ñ), dígitos y espacios; se recortan los extremos; vacía = ausente. | "Letras, números y espacios" en un banco colombiano debe incluir "Mamá" y "Compañía". | Si solo ASCII, se cambia la expresión regular en servidor y cliente. |
| S-09 | Cliente sin cuentas: `200` con lista vacía y tope completo (no 404). | Una lista vacía es un estado válido de la pantalla ("lista vacía" del enunciado). | — |
| S-10 | Las cuentas BLOQUEADAS **sí** se listan (con su estado) y la pantalla las muestra deshabilitadas. | El contrato incluye `estado: BLOQUEADA` en la lista; ocultarlas confundiría al cliente ("¿dónde está mi cuenta?"). | Si se prefiere ocultarlas, se filtra en el servicio. |
| S-11 | La "quincena" y los festivos **no cambian ninguna regla** de este corte: solo explican el pico de carga. | Ninguna regla del glosario depende de ellos. | Si hubiera un tope distinto en quincena, se agregaría como `ReglaTransferencia`. |
| S-12 | Las cuentas de origen del cliente simulado vienen de una constante del front (una sola: `AH-55120034`). | El contrato no tiene un endpoint de cuentas de origen y no se piden más endpoints. | Vendrían de otro servicio. |

## Decisiones

### D-01 Stack: Java 21 + Spring Boot 4.2 + Angular 22 + PostgreSQL 15
- **Tema:** stack
- **Contexto:** mi stack es Java/Spring Boot y Angular; el enunciado exige una base relacional y valora mantenibilidad para un equipo nuevo.
- **Alternativas consideradas:** (a) Spring Boot 3.5 — más material de consulta, pero Spring Initializr ya solo ofrece la línea 4.x y 3.5 ya no recibe actualizaciones; (b) .NET/React — otra pila que no domino, sin ganancia; (c) H2/MySQL — H2 no reproduce candados ni `NUMERIC`; MySQL no tiene candados de aviso.
- **Decisión:** Spring Boot 4.2.1 (Java 21 LTS como objetivo, aunque el equipo tiene JDK 24), Angular 22 y PostgreSQL 15 (el que trae Postgres.app).
- **Por qué:** usar la versión soportada evita deuda desde el día 1; Postgres da `NUMERIC` exacto, restricciones únicas, índices cubrientes y candados de aviso, que son la base de las decisiones D-04 y D-05.
- **Consecuencias y trade-offs:** el equipo aprende APIs recientes (cambiaron paquetes de pruebas, p. ej. `AutoConfigureMockMvc`); lo registré como riesgo R-15.
- **Dónde se ve:** `backend/pom.xml`, `frontend/package.json`.

### D-02 Un monorepo con `backend/` y `frontend/`, arquitectura por capas simple
- **Tema:** arquitectura
- **Contexto:** un solo corte vertical, equipo con recién vinculados.
- **Alternativas consideradas:** (a) hexagonal/puertos y adaptadores — más archivos y conceptos para 2 endpoints; (b) por capas `web → service → domain`; (c) un único módulo sin capas.
- **Decisión:** capas `web` (HTTP y DTO), `service` (reglas y transacción), `domain` (entidades y repositorios).
- **Por qué:** un junior encuentra todo por convención; la parte que sí necesita extensión (las reglas) tiene su propio punto de extensión (D-08).
- **Consecuencias y trade-offs:** las entidades JPA son también el modelo de dominio (sin traducción). Si el dominio crece mucho, habrá que separarlas.
- **Dónde se ve:** `backend/src/main/java/co/cordillera/transferencias/{web,service,domain}`.

### D-03 Montos: texto en la API, `BigDecimal`/`NUMERIC(12,2)` en el servidor, `BigInt` en el cliente
- **Tema:** datos
- **Contexto:** "ninguna capa usa punto flotante para montos".
- **Alternativas consideradas:** (a) enteros en centavos en la API — evita decimales pero el contrato exige una cadena `"1250000.50"`; (b) `double` — prohibido y pierde precisión (`0.1 + 0.2`); (c) `BigDecimal`/cadena.
- **Decisión:** la API recibe y devuelve **cadenas** validadas con el patrón del contrato; el servidor las convierte a `BigDecimal` con escala 2 y las guarda en `NUMERIC(12,2)`; el cliente nunca hace `parseFloat`: interpreta el texto y compara en centavos con `BigInt`.
- **Por qué:** `NUMERIC(12,2)` admite 10 dígitos enteros + 2 decimales, justo el patrón del contrato. `"1000"` se normaliza a `"1000.00"` para que la respuesta repetida sea idéntica.
- **Consecuencias y trade-offs:** hay que serializar con `toPlainString()` (si no, `BigDecimal` puede salir en notación científica). Una prueba del front verifica `0,10 + 0,20 = 0,30` en centavos.
- **Dónde se ve:** `SolicitudTransferencia.java`, `monto.ts`, `V1__esquema.sql`.

### D-04 Idempotencia en Postgres, en la misma fila de la transferencia
- **Tema:** arquitectura / datos
- **Contexto:** es la causa raíz del incidente: la clave vivía en una memoria LRU de 10.000 entradas (INCIDENTE.md).
- **Alternativas consideradas:** (a) caché en memoria más grande — retrasa el problema, se pierde al reiniciar y no se comparte entre instancias; (b) Redis con TTL de 24 h — buena opción, pero añade un componente y una **doble escritura** (Redis + Postgres) que puede quedar inconsistente: puede haber transferencia sin clave o clave sin transferencia; (c) tabla de idempotencia aparte — correcto, pero hay que escribir en dos tablas; (d) **columna + `UNIQUE (cliente_id, clave_idempotencia)` en `transferencia`**.
- **Decisión:** (d), más una huella SHA-256 del cuerpo normalizado (`hash_solicitud`) y el `tope_disponible` de la respuesta original.
- **Por qué:** la clave y la transferencia se confirman **en la misma transacción atómica**: es imposible tener una sin la otra. No tiene capacidad máxima ni expulsión, sobrevive a reinicios y es compartida por todas las instancias. La prueba `sinExpulsion` reproduce el fallo del incidente (10.500 transferencias de otros entre el original y el reintento) y pasa.
- **Consecuencias y trade-offs:** la tabla crece con el tráfico (R-05) y la búsqueda de la clave es una consulta a Postgres (~1 ms) en vez de un acceso a memoria; a 200 req/s es irrelevante (medido). La unicidad es *por cliente*, así que un UUID repetido por otro cliente no colisiona.
- **Dónde se ve:** `V1__esquema.sql` (`uq_transferencia_idempotencia`), `TransferenciaService.crear`, pruebas `Idempotencia`.

### D-05 Concurrencia: candado de aviso de Postgres por cliente
- **Tema:** patrón / rendimiento
- **Contexto:** dos POST simultáneos del mismo cliente pueden (a) pasarse del tope (cada uno lee el mismo total) y (b) crear dos filas con la misma clave antes de que alguno confirme.
- **Alternativas consideradas:** (a) `SELECT … FOR UPDATE` sobre una fila-resumen del tope por cliente/día — requiere una tabla y una fila por cliente y día, y mantenerla; (b) aislamiento `SERIALIZABLE` con reintentos — correcto pero produce fallos de serialización bajo carga y obliga a reintentar en la aplicación; (c) bloqueo optimista con versión — no cubre una **suma** sobre varias filas; (d) **`pg_advisory_xact_lock(hash(cliente))`** al empezar la transacción.
- **Decisión:** (d).
- **Por qué:** serializa solo las solicitudes del *mismo* cliente (clientes distintos no se bloquean entre sí), no necesita tablas nuevas, se libera solo al terminar la transacción y resuelve (a) y (b) con una sola línea. La restricción `UNIQUE` queda de red de seguridad.
- **Consecuencias y trade-offs:** un cliente que dispara muchas solicitudes concurrentes hace cola y ocupa conexiones (R-04). Un cliente con hash de candado en colisión con otro solo espera un poco (inocuo). Comprobé que las dos pruebas de concurrencia **fallan si quito el candado** (10 de 10 aceptadas en vez de 5; filas duplicadas).
- **Dónde se ve:** `TransferenciaService.bloquearCliente`, pruebas `Concurrencia`.

### D-06 Orden del flujo: repetición primero, luego reglas; los rechazos no se guardan
- **Tema:** diseño
- **Contexto:** en el incidente (L25) un reintento se evaluó como solicitud nueva y recibió 422 por el tope.
- **Alternativas consideradas:** (a) validar todo y luego mirar la clave; (b) guardar también los rechazos como respuesta idempotente; (c) **mirar primero la clave**, evaluar reglas solo si es nueva, no guardar rechazos.
- **Decisión:** (c).
- **Por qué:** repetir una solicitud que *sí* se aceptó debe devolver lo original aunque hoy el tope esté agotado o la cuenta se bloquee (prueba `repeticionConTopeAgotado`). Un rechazo no es un hecho que haya que preservar: el cliente puede corregirse o puede cambiar el día, y el mismo UUID debe poder reintentarse (prueba `rechazoNoSeGuarda`).
- **Consecuencias y trade-offs:** un cliente que reenvía la misma clave rechazada vuelve a pasar por las reglas (coste mínimo). El `topeDisponible` de una repetición es el de la respuesta original, no el actual.
- **Dónde se ve:** `TransferenciaService.crear`.

### D-07 Día de tope y reloj inyectado
- **Tema:** diseño / pruebas
- **Contexto:** el día de tope es el calendario colombiano (UTC−5); T-9001 (04:40Z) es del 9 de marzo en Colombia y **no** suma el 10.
- **Alternativas consideradas:** (a) `LocalDate.now()` con la zona del servidor — falla si el servidor está en UTC; (b) restar 5 horas a mano; (c) `ZoneId.of("America/Bogota")` sobre un `Clock` inyectado; (d) un contador materializado por cliente y día.
- **Decisión:** (c), con la suma calculada en consulta (índice cubriente `(cliente_id, creada_en) INCLUDE (monto, estado)`).
- **Por qué:** la zona nombrada es correcta y explícita; el `Clock` permite probar la medianoche exacta (`04:59:59Z` vs `05:00:00Z`). Una suma indexada evita mantener un contador que podría desincronizarse al cambiar el estado de una transferencia (RECHAZADA deja de sumar).
- **Consecuencias y trade-offs:** la suma lee las filas del día del cliente (pocas). Si un cliente tuviera miles al día habría que materializar (d).
- **Dónde se ve:** `TopeDiario`, `RelojConfig`, `RelojMutable`, `CuentasInscritasApiTest.bordeDiaDeTope`.

### D-08 Reglas de negocio como componentes enchufables (`ReglaTransferencia`)
- **Tema:** patrón
- **Contexto:** "el equipo, con varios desarrolladores recién vinculados, pueda ampliarlo" y la guía de la regla de las 24 h.
- **Alternativas consideradas:** (a) `if` dentro de `TransferenciaService` — simple al inicio, pero el servicio crece y toda regla toca el mismo archivo; (b) motor de reglas externo (Drools) — desproporcionado; (c) interfaz + `@Order` con inyección de `List<ReglaTransferencia>`.
- **Decisión:** (c). Hoy hay una regla (`ReglaTopeDiario`); las comprobaciones de cuenta (404/409) y repetición se quedan en el servicio porque ocurren **antes** de poder evaluar reglas.
- **Por qué:** agregar una regla = una clase nueva sin tocar el servicio ni el controlador. Lo verifiqué implementando la regla de las 24 h en 25 líneas y 3 pruebas (código en `GUIA-EXTENSION.md`).
- **Consecuencias y trade-offs:** una indirección más para una sola regla; el orden depende de `@Order` (documentado en la guía).
- **Dónde se ve:** `ReglaTransferencia`, `ReglaTopeDiario`, `ContextoTransferencia`.

### D-09 Pruebas de integración contra un Postgres real y local
- **Tema:** pruebas
- **Contexto:** las garantías importantes (candado, `UNIQUE`, `NUMERIC`, suma por fechas) son comportamiento de la base.
- **Alternativas consideradas:** (a) H2 en modo PostgreSQL — arranca rápido pero no tiene `pg_advisory_xact_lock` ni idéntica semántica; (b) Testcontainers — lo ideal, pero **no hay Docker** en el equipo; (c) mockear los repositorios — no probaría nada de lo que importa; (d) Postgres.app local con una base `transferencias_test`.
- **Decisión:** (d); `test-all.sh` recrea esa base limpia en cada ejecución.
- **Por qué:** prueba el comportamiento real. Las pruebas devuelven la base a la semilla en cada `@BeforeEach`.
- **Consecuencias y trade-offs:** quien evalúe necesita Postgres local (documentado en el README). En CI habría que usar Testcontainers (R-14).
- **Dónde se ve:** `PruebaBase.java`, `application-test.properties`, `test-all.sh`.

### D-10 Esquema y semilla con Flyway; `ddl-auto=validate`
- **Tema:** datos / operación
- **Contexto:** "carga los datos con un solo comando".
- **Alternativas consideradas:** (a) `data.sql` + `ddl-auto=create` — no es repetible ni seguro en producción; (b) script manual — no es "un solo comando"; (c) Flyway versionado.
- **Decisión:** (c): `V1` esquema, `V2` semilla. Arrancar el servicio las aplica; Hibernate solo **valida** que el modelo coincide con el esquema (me avisó de una discrepancia real: `CHAR` vs `VARCHAR`).
- **Por qué:** el esquema se versiona y se revisa como código. El hash de las transferencias semilla se calcula **en SQL** con la misma fórmula que Java, de modo que sus claves participan de la idempotencia (prueba `claveDeLaSemilla`).
- **Consecuencias y trade-offs:** las migraciones aplicadas no se editan; el perfil `perf` agrega `V3` con 500 clientes solo para medir (D-18).
- **Dónde se ve:** `backend/src/main/resources/db/migration`.

### D-11 Contrato de errores y códigos HTTP
- **Tema:** diseño
- **Contexto:** el contrato fija 400/404/409/422 y deja huecos (401, clave reutilizada).
- **Alternativas consideradas:** (a) `ProblemDetail` (RFC 9457) — estándar, pero el contrato ya define su forma ("lista de campos y motivo"); (b) cuerpo propio uniforme.
- **Decisión:** (b): `{codigo, mensaje, errores[{campo,motivo}], topeDisponible?}` en todos los errores. `codigo` es estable y es lo que decide el front; el texto es para humanos. 404 igual para "no existe" y "es de otro cliente". `server.error.include-message=never` y sin trazas.
- **Por qué:** una forma única simplifica el cliente; el 404 uniforme no revela qué cuentas existen.
- **Consecuencias y trade-offs:** no es `application/problem+json`; migrable si el banco lo estandariza.
- **Dónde se ve:** `ErrorApi`, `ApiExceptionHandler`.

### D-12 Protección del número de cuenta en el servidor
- **Tema:** seguridad
- **Contexto:** el número completo nunca sale; respuestas, registros y pantalla muestran 4 dígitos.
- **Alternativas consideradas:** (a) confiar en que nadie lo serialice; (b) enmascarar en un serializador; (c) **no tener** el número en ningún DTO y sobrescribir `toString()` de la entidad.
- **Decisión:** (c): `CuentaDto` no tiene un campo `numero`; `numeroEnmascarado()` es el único acceso; `toString()` enmascara; no hay `@Data`/Lombok. Cada prueba de respuesta comprueba que los números completos no aparecen en el cuerpo, ni en errores.
- **Por qué:** lo que no existe en el DTO no se puede filtrar por descuido al agregar un campo. Revisé el log de una ejecución real: 0 apariciones.
- **Consecuencias y trade-offs:** el número está en claro en la base (R-06) — fuera del alcance de la aplicación.
- **Dónde se ve:** `CuentaInscrita`, `RespuestaCuentas`, `CuentasInscritasApiTest.noExponeNumeroCompleto`.

### D-13 Validación en dos capas con las mismas reglas
- **Tema:** seguridad / diseño
- **Contexto:** "validación coherente en cliente y servidor".
- **Alternativas consideradas:** (a) validar solo en el servidor — mala experiencia; (b) solo en el cliente — inseguro; (c) ambas, con la misma regla y los mismos mensajes; (d) generar los validadores desde un esquema OpenAPI — ideal, pero excede el corte.
- **Decisión:** (c). Servidor: Bean Validation (`@Pattern`, `@Size`, `@MontoMinimo`). Cliente: `montoValidator` y `descripcionValidator`. Los errores 400 del servidor se pintan en el campo correspondiente.
- **Por qué:** el servidor es la autoridad (el cliente puede saltarse); el cliente ahorra viajes.
- **Consecuencias y trade-offs:** las reglas están duplicadas a mano (riesgo de divergencia); lo mitigan las pruebas de ambos lados con los mismos casos borde (999,99 / 1.000,00; 30 / 31 caracteres).
- **Dónde se ve:** `SolicitudTransferencia.java`, `validadores.ts`.

### D-14 El monto se interpreta solo en formato colombiano; se rechaza `1250.50`
- **Tema:** diseño / seguridad
- **Contexto:** los clientes **pegan** valores como `1.250.000,50`. `1.250` en es-CO son mil doscientos cincuenta; en EE. UU. es uno coma veinticinco.
- **Alternativas consideradas:** (a) `parseFloat`/`Number` — quita los puntos mal o devuelve basura y viola la restricción de punto flotante; (b) heurística que adivina el formato — puede equivocarse 1000×; (c) analizador estricto de es-CO sobre texto.
- **Decisión:** (c): acepta `1.250.000,50`, `1250000,5`, `$ 1.250.000`, `COP 5.000` y espacios no separables o invisibles de chats; **rechaza** `1250.50`, `1,250,000.50`, `1.25`, 3 decimales y más de 10 enteros, con un mensaje que muestra el formato esperado. Además, una **vista previa** ("Se enviarán $ 1.250.000,50") y una advertencia si supera el tope.
- **Por qué:** ante la ambigüedad es mejor pedir al cliente que corrija que mover mil veces el dinero.
- **Consecuencias y trade-offs:** quien pega formato anglosajón recibe un error (se explica el formato). 40 pruebas cubren los casos.
- **Dónde se ve:** `monto.ts`, `monto.spec.ts`.

### D-15 La clave de idempotencia se genera por *intención* y se reutiliza en los reintentos
- **Tema:** patrón
- **Contexto:** es la mitad cliente del incidente; la hipótesis de Canales era que el cliente cambiaba de clave (era falsa) pero el diseño debe asegurarlo igualmente.
- **Alternativas consideradas:** (a) clave nueva por clic — duplicaría en cada reintento; (b) derivar la clave de los datos (hash) — dos transferencias legítimas iguales colisionarían; (c) UUID por intención guardado en memoria y reutilizado hasta éxito o cambio de datos; (d) guardarla en `sessionStorage` — prohibido (ningún dato de la transferencia en el navegador) y no sobreviviría de todos modos a un cierre.
- **Decisión:** (c), con la huella de la solicitud: si el cliente cambia un dato, es otra intención.
- **Por qué:** un tiempo agotado o un 5xx son **inciertos**: el formulario se bloquea (no se pueden editar los datos), se ofrece "Reintentar" (misma clave) y "Cambiar los datos" (clave nueva, con la advertencia de revisar movimientos). Un doble clic no envía dos solicitudes.
- **Consecuencias y trade-offs:** si el cliente recarga la página pierde la clave; un reintento tras recargar es una intención nueva (R-09 lo cubre con la consulta de movimientos).
- **Dónde se ve:** `nueva-transferencia.ts` (`intencion`, `alFallar`), pruebas de "resultado incierto".

### D-16 Tiempo de espera del cliente: 10 s y tratamiento de resultado incierto
- **Tema:** diseño
- **Contexto:** el cliente antiguo usaba 8 s y el servidor tardó 8,4–9,2 s en el pico (L09, L17, L23).
- **Alternativas consideradas:** (a) 8 s — se rinde justo antes de que el servidor termine; (b) 30 s — el cliente espera demasiado; (c) 10 s **y** hacer que un fallo sea seguro.
- **Decisión:** (c). Lo importante no es el número sino que un tiempo agotado se trate como *incierto* (mensaje honesto, misma clave) y que el servidor falle rápido (D-04, pool con `connection-timeout=2s`).
- **Por qué:** con idempotencia durable el cliente puede reintentar sin riesgo; el tiempo exacto es secundario.
- **Consecuencias y trade-offs:** el cliente puede esperar hasta 10 s en el peor caso.
- **Dónde se ve:** `transferencias-api.ts`, `application.properties`.

### D-17 Angular sin librerías de UI, con CSS propio y formularios reactivos
- **Tema:** stack / diseño
- **Contexto:** una sola pantalla; WCAG 2.2 AA; no se pide diseño visual elaborado.
- **Alternativas consideradas:** (a) Angular Material — accesible pero grande y con estilos que hay que sobreescribir; (b) PrimeNG — igual; (c) HTML nativo + CSS propio.
- **Decisión:** (c) con componentes *standalone*, `ReactiveFormsModule` y *signals*.
- **Por qué:** los controles nativos (`<input>`, `<select>`, radios, `<fieldset>`) ya son accesibles por teclado y lector de pantalla; menos código, menos riesgo. Fuentes **del sistema**: no depende de un CDN (el incidente L10 muestra una CSP que bloquea uno).
- **Consecuencias y trade-offs:** diseño sobrio; si se quiere una identidad visual, se agregan estilos.
- **Dónde se ve:** `nueva-transferencia.{ts,html,css}`, `styles.css`.

### D-18 Accesibilidad: decisiones concretas
- **Tema:** diseño / pruebas
- **Contexto:** WCAG 2.2 AA, 320 px, teclado.
- **Decisiones y razones:**
  - **Cuentas destino como grupo de radios** (`<fieldset>`/`<legend>`, mismo `name`): una sola parada de tabulación y flechas. *Lo detectó mi propia prueba de teclado: sin `name` cada radio era un grupo aparte.*
  - **Cuentas bloqueadas deshabilitadas con texto "Bloqueada, no disponible"**: no dependen del color (1.4.1).
  - **Errores:** resumen enfocado al enviar con enlaces a cada campo, y cada error junto al campo con `aria-describedby`, `aria-invalid` y un prefijo "Error:" solo para lectores (3.3.1, 3.3.3, 2.4.3).
  - **Foco** movido al aviso que aparece (éxito, rechazo, incierto, error de carga) para que el lector de pantalla lo anuncie sin duplicar (4.1.3).
  - **Foco visible** con doble anillo (2.4.7, 2.4.11), **objetivos de 44 px** (2.5.8 exige 24), **enlace "Saltar al contenido"** (2.4.1), `lang="es"`, **reflow** a 320 px y con texto al 200 % (1.4.10, 1.4.4).
  - **Contraste** ≥ 4,5:1 en textos y ≥ 3:1 en bordes de controles (1.4.3, 1.4.11).
- **Alternativas consideradas:** `<select>` para el destino (más corto en pantalla pero oculta las cuentas y su estado); un botón deshabilitado en vez de `aria-disabled` (un botón deshabilitado deja al usuario sin saber por qué).
- **Consecuencias y trade-offs:** ocupa más alto que un `<select>`. El botón queda con `aria-disabled` y el servicio ignora un doble envío.
- **Dónde se ve:** plantilla y CSS del componente, `e2e/accesibilidad.e2e.ts`.

### D-19 Verificación de accesibilidad: axe-core + Playwright sobre Chrome real
- **Tema:** pruebas
- **Contexto:** se exige una revisión automática de la pantalla.
- **Alternativas consideradas:** (a) Lighthouse — puntúa pero es menos preciso por regla; (b) pa11y — similar a axe, menos integración con estados; (c) `jest-axe` sobre jsdom — jsdom no calcula contraste ni disposición; (d) **`@axe-core/playwright` con Chrome instalado**, API simulada con `page.route`.
- **Decisión:** (d), con etiquetas `wcag2a/2aa/21a/21aa/22aa` y `best-practice`, ejecutado sobre **9 estados** (formulario, lleno, cargando, vacío, error de red, errores de validación, tope, incierto, en proceso) más pruebas de reflow a 320 px, zoom 200 %, objetivos táctiles, uso solo con teclado y foco visible.
- **Por qué:** estados reales en un navegador real; sin depender del backend (determinista).
- **Consecuencias y trade-offs:** **la revisión automática detecta solo una parte de los problemas WCAG** (suele hablarse de 30–40 %). **No probé** con lector de pantalla real (VoiceOver/NVDA), ni Firefox/Edge (solo Chrome), ni contraste en modo de alto contraste. La declaración de "cumple AA" requiere esa revisión manual.
- **Dónde se ve:** `frontend/e2e/accesibilidad.e2e.ts`, `frontend/playwright.config.ts`.

### D-20 Pruebas del cliente: Vitest + jsdom con `HttpTestingController`
- **Tema:** pruebas
- **Contexto:** Angular 22 trae Vitest por defecto.
- **Alternativas consideradas:** (a) Karma/Jasmine — descontinuado; (b) probar contra el backend real en cada prueba — lento y frágil; (c) Vitest con la API simulada a nivel HTTP.
- **Decisión:** (c). 66 pruebas: el analizador de montos (40) y el componente (26), incluido el caso del incidente (tiempo agotado → misma clave) y "doble clic = una solicitud".
- **Por qué:** el comportamiento crítico del cliente (la clave) se prueba sin red.
- **Consecuencias y trade-offs:** no hay prueba "de extremo a extremo" automatizada contra el backend real; la hice a mano con `curl` (README).
- **Dónde se ve:** `*.spec.ts`.

### D-21 Medición de rendimiento con k6 y modelo de llegada constante
- **Tema:** rendimiento
- **Contexto:** p95 ≤ 300 ms y 0 errores a 200 req/s sostenidas.
- **Alternativas consideradas:** (a) JMeter — más pesado de versionar; (b) `ab`/`wrk` — sin escenarios ni umbrales; (c) **k6 con `constant-arrival-rate`**.
- **Decisión:** (c), 15 s de calentamiento (50 req/s) y 60 s a **200 req/s**, 500 clientes sintéticos, una `Idempotency-Key` nueva por iteración (perfil `perf` con `V3`). Umbrales automáticos: p95 ≤ 300 ms, 0 fallos, 100 % de 201.
- **Por qué:** una tasa de llegada constante no se frena cuando el servidor se frena (evita la "omisión coordinada" de los modelos de usuarios fijos), y reproduce el tráfico real: muchos clientes distintos.
- **Resultado (esta máquina: Apple M1 Pro, 10 núcleos, 16 GB; k6, servicio y Postgres en la misma máquina):** 12.752 solicitudes, **100 % 201**, 0 fallos, 12.752 transferencias creadas con 12.752 claves distintas. **p95 = 6,9 ms** (sostenido), media 4,4 ms, máximo 58,6 ms.
- **Extrapolación a producción:**
  1. *Meta = pico real.* 12.000/min = **200/s**: la prueba reproduce exactamente el pico de quincena.
  2. *Ley de Little:* 200 req/s × 4,4 ms ≈ **0,9 conexiones ocupadas en promedio** de las 30 del pool → ~30× de holgura antes de saturar el pool.
  3. *Red real:* hay ~6 viajes a la base por solicitud; con 1–2 ms de latencia entre la aplicación y la base serían +6–12 ms. Seguiría muy por debajo de 300 ms (≈ 20–30× de margen).
  4. *Escala horizontal:* el servicio no guarda estado y el candado es por cliente, así que más instancias suman capacidad hasta el límite de escrituras de Postgres.
- **Lo que esta medición NO demuestra:** la tabla de prueba tiene ~13.000 filas, no millones (el costo de los índices crece con `log n`, pero habría que confirmarlo); no hay TLS ni pasarela en medio; el pool de producción compite con otras instancias (R-02). Hay que repetirla en un entorno con datos y red parecidos a producción antes de confiar en el margen.
- **Dónde se ve:** `perf/transferencias.js`, `perf/medir.sh`, `perf/resultado-referencia.txt`.

### D-22 Proceso: commits pequeños y un solo comando de pruebas
- **Tema:** proceso
- **Decisión:** historial de commits pequeños por tema (esquema, dominio, web, pruebas, cliente, accesibilidad, rendimiento, documentos) y `./test-all.sh` que recrea la base de pruebas y corre servidor + cliente + accesibilidad.
- **Alternativas consideradas:** un Makefile (no está instalado por defecto en todas partes), `npm` en la raíz (mezcla stacks).
- **Por qué:** "un solo comando documentado"; la historia se revisa.
- **Dónde se ve:** `test-all.sh`, `git log`.

### D-23 Uso de IA
- **Tema:** proceso
- **Decisión:** usé un asistente de IA para generar código y borradores; las decisiones de diseño de las secciones anteriores las revisé y las defiendo. Para no entregar lo que no pude comprobar: verifiqué los resultados ejecutándolos (los tests, la medición de carga, el cálculo del incidente), hice **mutación manual** (quité el candado y las pruebas de concurrencia fallaron), y probé el código de la guía de extensión aplicándolo realmente.
- **Consecuencias:** hubo errores reales que la verificación detectó y se corrigieron en el camino: tipo de columna `CHAR/VARCHAR`, versión de Spring Boot, `tope_disponible` ausente en repeticiones de la semilla, el "Cargando…" que ocultaba el aviso tras un 409, y los radios sin `name`.

## Lo que dejé fuera y por qué

| Qué | Por qué |
|---|---|
| Autenticación real, JWT, sesiones | El enunciado lo excluye; `X-Cliente-Id` se simula (R-01 lo marca bloqueante antes de producción). |
| Validar la propiedad de la cuenta de origen | No hay tabla ni endpoint de cuentas de origen (S-03, R-03). |
| Observabilidad (Actuator, métricas, correlación) y alertas | Fuera del corte; es el riesgo R-12 y la lección más importante del incidente. |
| Docker/Testcontainers, CI | No hay Docker en el equipo (D-09, R-14). |
| Redis o caché de lecturas | No hace falta: la lectura de cuentas es una consulta indexada y la medición lo respalda. |
| Paginación de cuentas | Un cliente tiene pocas cuentas inscritas; añadiría complejidad al contrato. |
| CSP y cabeceras de seguridad en el front | Dependen del servidor web/pasarela (R-13); el front no carga recursos externos. |
| Documentación OpenAPI generada | El contrato ya viene dado; se podría generar para validar que se cumple. |
| Internacionalización | Un solo idioma y una sola moneda (COP). |
| Pruebas en Firefox y Edge, y con lector de pantalla real | Solo Chrome instalado; la revisión manual es el siguiente paso (D-19). |
| Tarea de depuración/archivo de la tabla | A este volumen no urge (R-05, R-11). |
| Implementar la regla de las 24 h | El enunciado pide la **guía**; la verifiqué aplicándola y la revertí. |

## Si tuviera más tiempo

1. **Autenticación en el servicio** (verificar un token firmado de la pasarela) y validar la cuenta de origen contra el servicio de cuentas — son los dos bloqueantes de producción.
2. **Observabilidad:** métricas de p95/p99, pool, tasa de repeticiones; alertas; ID de correlación; conciliación automática de pares con misma clave (lo que habría detectado el incidente en minutos).
3. **Testcontainers + CI** y prueba de carga en un entorno con millones de filas y red real; particionado por hash de `cliente_id` si la tabla lo pide.
4. **Revisión de accesibilidad manual** con VoiceOver y NVDA, y pruebas en Firefox y Edge.
5. **Generar los validadores del cliente desde el contrato OpenAPI** para eliminar la duplicación de reglas (D-13).
6. **Prueba de extremo a extremo** con el front real contra el backend real (Playwright con ambos levantados).
7. Consulta de **movimientos/estado** de una transferencia, para cerrar el caso del resultado incierto (R-09).
