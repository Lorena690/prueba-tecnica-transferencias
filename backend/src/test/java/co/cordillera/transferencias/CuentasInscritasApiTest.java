package co.cordillera.transferencias;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CuentasInscritasApiTest extends PruebaBase {

    @Test
    @DisplayName("C-1001 ve sus 3 cuentas y un tope de 500000.00 (T-9003 RECHAZADA no suma; T-9001 es del día anterior en Colombia)")
    void listaCuentasYTope() throws Exception {
        listar("C-1001")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cuentas.length()").value(3))
                .andExpect(jsonPath("$.cuentas[0].id").value("CI-01"))
                .andExpect(jsonPath("$.cuentas[0].alias").value("Arriendo"))
                .andExpect(jsonPath("$.cuentas[0].numeroEnmascarado").value("XXXXXX4821"))
                .andExpect(jsonPath("$.cuentas[2].estado").value("BLOQUEADA"))
                .andExpect(jsonPath("$.topeDisponible").value("500000.00"));
    }

    @Test
    @DisplayName("El número completo de la cuenta nunca sale en la respuesta")
    void noExponeNumeroCompleto() throws Exception {
        listar("C-1001")
                .andExpect(content().string(not(containsString("0012004821"))))
                .andExpect(content().string(not(containsString("3001877712"))))
                .andExpect(content().string(not(containsString("4410093355"))))
                .andExpect(jsonPath("$.cuentas[0].numero").doesNotExist());
    }

    @Test
    @DisplayName("No muestra cuentas de otros clientes")
    void soloCuentasPropias() throws Exception {
        listar("C-2002")
                .andExpect(jsonPath("$.cuentas.length()").value(1))
                .andExpect(jsonPath("$.cuentas[0].id").value("CI-04"))
                .andExpect(jsonPath("$.topeDisponible").value("2600000.00")); // 3.000.000 - T-9004 APLICADA 400.000
    }

    @Test
    @DisplayName("Cliente sin cuentas: lista vacía y tope completo")
    void clienteSinCuentas() throws Exception {
        listar("C-9999")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cuentas.length()").value(0))
                .andExpect(jsonPath("$.topeDisponible").value("3000000.00"));
    }

    @Test
    @DisplayName("Sin X-Cliente-Id o con formato inválido: 401")
    void sinCliente() throws Exception {
        mvc.perform(get("/v1/cuentas-inscritas")).andExpect(status().isUnauthorized());
        listar("' or 1=1 --").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Borde del día de tope: la medianoche se mide en hora de Colombia (UTC-5), no en UTC")
    void bordeDiaDeTope() throws Exception {
        // 2026-03-10T04:59:59Z = 9 de marzo 23:59:59 en Colombia: aún es el día de T-9001 (1.2M); T-9002 es del día siguiente.
        reloj.fijar("2026-03-10T04:59:59Z");
        listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("1800000.00"));

        // 2026-03-10T05:00:00Z = 10 de marzo 00:00:00 en Colombia: empieza un día nuevo; T-9001 ya no suma.
        reloj.fijar("2026-03-10T05:00:00Z");
        listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("500000.00"));

        // 2026-03-11T04:59:59Z = 10 de marzo 23:59:59: último segundo del día, T-9002 aún suma.
        reloj.fijar("2026-03-11T04:59:59Z");
        listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("500000.00"));

        // 2026-03-11T05:00:00Z = 11 de marzo 00:00:00: el tope se renueva por completo.
        reloj.fijar("2026-03-11T05:00:00Z");
        listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("3000000.00"));
    }
}
