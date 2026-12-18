# Guía: cómo agregar una regla nueva al corte de transferencias

**Para:** un desarrollador junior que acaba de llegar al equipo. **Tiempo estimado:** 30–40 minutos.

**La regla de ejemplo** (la que vas a agregar): *una cuenta inscrita hace menos de 24 horas solo puede recibir hasta 500.000,00 por transferencia.*

> El código de esta guía **está verificado**: se aplicó tal cual sobre el repositorio y las pruebas de abajo pasaron. No forma parte del corte entregado a propósito, para que puedas practicar.

---

## 0. Mapa mental (2 minutos)

Una transferencia entra por `POST /v1/transferencias` y recorre siempre el mismo camino:

```
TransferenciasController        valida el formato (Bean Validation) y llama al servicio
   └─ TransferenciaService.crear()   ← el orden aquí importa, no lo cambies:
        1. toma un candado por cliente        (evita carreras: dos POST a la vez no se pasan del tope)
        2. ¿repetición? (misma Idempotency-Key) → devuelve lo original y TERMINA
        3. ¿la cuenta es del cliente y está ACTIVA?  → 404 / 409
        4. ejecuta TODAS las `ReglaTransferencia`    ← aquí vive tu regla nueva
        5. guarda la transferencia PENDIENTE
```

Cada regla de negocio es **una clase pequeña** que implementa `ReglaTransferencia`. Spring las encuentra solas (son `@Component`) y `TransferenciaService` las ejecuta en el orden de `@Order`. **No hay que tocar el servicio, ni el controlador, ni el front.** Hoy existe una: `ReglaTopeDiario` (`@Order(10)`). Ábrela y léela antes de seguir: tiene 20 líneas.

## 1. Decide qué devuelve la regla (5 minutos)

Antes de escribir código, responde estas cuatro preguntas. Las respuestas para esta regla:

| Pregunta | Respuesta | Por qué |
|---|---|---|
| ¿Qué HTTP status? | **422** | Es una regla de negocio (como el tope diario). 400 es para datos mal formados; 404/409 son de la cuenta. |
| ¿Qué `codigo`? | `CUENTA_NUEVA_LIMITE` | El front y otros sistemas deciden por el código, **nunca** por el texto. Cámbialo y rompes a quien lo use. |
| ¿Qué `mensaje`? | Texto en español, claro para el cliente final | El front lo muestra tal cual en los 422 que no conoce. |
| ¿Antes o después del tope diario? | **Antes** (`@Order(5)`) | Es la regla más específica: si falla, el cliente debe ver ese motivo. |

Un detalle del enunciado que hay que decidir **y escribir**: "hace menos de 24 horas". Con 24 h exactas la cuenta **ya no es nueva**. Esa decisión se documenta en `DECISIONES.md` (paso 5).

## 2. Escribe la regla (10 minutos)

Crea `backend/src/main/java/co/cordillera/transferencias/service/ReglaCuentaNueva.java`:

```java
package co.cordillera.transferencias.service;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Una cuenta inscrita hace menos de 24 horas solo puede recibir hasta 500.000,00 por transferencia. */
@Component
@Order(5) // antes que el tope diario (10): es la regla más específica
public class ReglaCuentaNueva implements ReglaTransferencia {

    static final Duration ANTIGUEDAD_MINIMA = Duration.ofHours(24);
    static final BigDecimal LIMITE = new BigDecimal("500000.00");

    @Override
    public void validar(ContextoTransferencia c) {
        boolean esNueva = c.ahora().isBefore(c.cuentaDestino().getInscritaEn().plus(ANTIGUEDAD_MINIMA));
        if (esNueva && c.monto().compareTo(LIMITE) > 0) {
            throw new ReglaNegocioException(HttpStatus.UNPROCESSABLE_ENTITY, "CUENTA_NUEVA_LIMITE",
                    "Una cuenta inscrita hace menos de 24 horas admite hasta $ 500.000,00 por transferencia.");
        }
    }
}
```

Por qué está escrita así (todo esto lo preguntan en revisión de código):

- **Usa `c.ahora()`, no `Instant.now()`.** `ahora` viene del `Clock` inyectado: así las pruebas pueden fijar la hora. Con `Instant.now()` no podrías probar el borde de las 24 h.
- **Usa `isBefore(inscritaEn + 24 h)`**: "menos de 24 h" es estrictamente anterior. A las 24 h exactas ya no aplica.
- **Compara con `compareTo`, nunca con `equals`** ni `double`: `500000.00` y `500000.0` son iguales para `compareTo` pero no para `equals`, y los montos **nunca** usan `float`/`double`.
- **Lanza `ReglaNegocioException`**: el `ApiExceptionHandler` la convierte sola en el JSON de error. No construyas respuestas a mano.
- **No consultes la base de datos** si no lo necesitas: `c.cuentaDestino()` ya trae `inscritaEn`. Cada consulta extra se multiplica por 200 solicitudes por segundo.

## 3. Escribe las pruebas (10 minutos)

Los casos borde importan más que el caso feliz. Para esta regla son: **23 h 59 min 59 s** (nueva), **24 h exactas** (ya no es nueva), **500.000,00 exactos** (pasa), **500.000,01** (no pasa) y una **cuenta antigua** (no se ve afectada).

Las cuentas semilla son todas antiguas, así que la prueba **crea las suyas** con la fecha que necesita. El reloj de las pruebas marca `2026-03-10T15:00:00Z`.

Crea `backend/src/test/java/co/cordillera/transferencias/ReglaCuentaNuevaTest.java`:

```java
package co.cordillera.transferencias;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReglaCuentaNuevaTest extends PruebaBase {

    // El reloj de las pruebas marca 2026-03-10T15:00:00Z.
    @BeforeEach
    void crearCuentas() {
        insertar("CI-N1", "2026-03-09T15:00:01Z"); // 23 h 59 min 59 s -> NUEVA
        insertar("CI-N2", "2026-03-09T15:00:00Z"); // exactamente 24 h  -> ya NO es nueva
    }

    @AfterEach
    void borrarCuentas() {
        jdbc.update("delete from transferencia where cuenta_inscrita_id in ('CI-N1','CI-N2')");
        jdbc.update("delete from cuenta_inscrita where id in ('CI-N1','CI-N2')");
    }

    private void insertar(String id, String inscritaEn) {
        jdbc.update("""
                insert into cuenta_inscrita (id, cliente_id, alias, banco, tipo, numero, estado, inscrita_en)
                values (?, 'C-2002', 'Nueva', 'Banco Cordillera', 'AHORROS', '5550001111', 'ACTIVA', ?::timestamptz)""",
                id, inscritaEn);
    }

    private org.springframework.test.web.servlet.ResultActions a(String cuenta, String monto) throws Exception {
        return transferir("C-2002", UUID.randomUUID().toString(), cuerpo("AH-77013390", cuenta, monto, null));
    }

    @Test
    @DisplayName("Cuenta de 23 h 59 min 59 s: 500000.00 pasa y 500000.01 se rechaza")
    void cuentaNueva() throws Exception {
        a("CI-N1", "500000.00").andExpect(status().isCreated());
        a("CI-N1", "500000.01").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CUENTA_NUEVA_LIMITE"));
    }

    @Test
    @DisplayName("Cuenta de exactamente 24 h: ya no tiene el límite")
    void cuentaDeVeinticuatroHoras() throws Exception {
        a("CI-N2", "600000.00").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Una cuenta antigua (semilla) no se ve afectada")
    void cuentaAntigua() throws Exception {
        transferir("C-2002", UUID.randomUUID().toString(), cuerpo("AH-77013390", "CI-04", "600000.00", null))
                .andExpect(status().isCreated());
    }
}
```

Notas: la prueba hereda de `PruebaBase` (que ya trae `mvc`, `jdbc`, `reloj` y limpia las transferencias de cada prueba) y **limpia lo que inserta** en `@AfterEach`; si no, ensucia a las demás.

Ejecútala sola (más rápido) y luego todas:

```bash
cd backend
./mvnw test -Dtest=ReglaCuentaNuevaTest     # solo la tuya
cd .. && ./test-all.sh                       # todo: servidor + cliente + accesibilidad
```

**Comprueba que tu prueba sirve:** comenta la línea `throw new ReglaNegocioException(...)` y confirma que `cuentaNueva` **falla**. Una prueba que nunca ha fallado no demuestra nada.

## 4. ¿Y el front? (2 minutos)

**No hay que tocarlo.** `nueva-transferencia.ts` ya muestra el `mensaje` del servidor en cualquier 422 que no sea `TOPE_EXCEDIDO`, con el título "No pudimos procesar la solicitud" y conservando los datos que el cliente escribió. Hay una prueba que lo garantiza (`422 de una regla nueva: muestra el mensaje que envía el servidor`).

Si quisieras **prevenir** el error (avisar antes de enviar), sería una mejora aparte: la API de cuentas tendría que exponer la fecha de inscripción. No lo hagas sin acordarlo: cambia el contrato.

## 5. Documenta (5 minutos)

Agrega una entrada a `DECISIONES.md` (copia el formato de las existentes) con: qué decidiste (24 h exactas = ya no es nueva; 422 y no 400/409), qué alternativas hubo (meter el `if` dentro de `TransferenciaService`; guardar un campo `es_nueva` en la base) y por qué elegiste la tuya.

## Errores típicos (revísalos antes de pedir revisión)

| Error | Consecuencia |
|---|---|
| Poner el `if` dentro de `TransferenciaService` o del controlador | El servicio crece con cada regla y nadie se atreve a tocarlo. Para eso existe la interfaz. |
| Usar `Instant.now()` o `LocalDate.now()` | No puedes probar los bordes de tiempo. |
| Calcular fechas en UTC cuando la regla habla de "día" | El día de tope es en **hora de Colombia** (`TopeDiario.ZONA_COLOMBIA`). Esta regla usa horas absolutas (24 h), por eso no necesita zona. |
| Devolver el número de cuenta completo en el mensaje | **Nunca** sale del servidor. Usa `numeroEnmascarado()`. |
| Cambiar el `codigo` de una regla existente | Rompe a los clientes que deciden por él. |
| Guardar el rechazo "para reintentos" | Los rechazos **no** se guardan: un reintento se vuelve a evaluar (la cuenta puede cumplir 24 h mañana). |

## Lista de verificación

- [ ] La regla es una clase `@Component` que implementa `ReglaTransferencia` y tiene `@Order`.
- [ ] Usa `c.ahora()` y `BigDecimal.compareTo`.
- [ ] Tiene pruebas de los bordes (23:59:59, 24:00:00, ±0,01) y de la cuenta no afectada.
- [ ] Verificaste que la prueba **falla** sin la regla.
- [ ] `./test-all.sh` termina en verde.
- [ ] Entrada nueva en `DECISIONES.md`.
- [ ] Commits pequeños: uno para la regla, otro para las pruebas.
