package co.cordillera.transferencias;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Pruebas de integración contra Postgres real (base transferencias_test): los candados y NUMERIC
 * deben comportarse como en producción, por eso no se usa H2.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class PruebaBase {

    @TestConfiguration
    static class RelojConfigPrueba {
        @Bean
        @Primary
        RelojMutable relojPrueba() {
            return new RelojMutable();
        }
    }

    static final String CUENTA_ORIGEN = "AH-55120034";

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected RelojMutable reloj;

    /** Deja la base como la semilla: borra solo lo que crearon las pruebas. */
    @BeforeEach
    void restaurarSemilla() {
        jdbc.update("delete from transferencia where id not in ('T-9001','T-9002','T-9003','T-9004')");
        reloj.reiniciar();
    }

    protected static String cuerpo(String origen, String cuentaId, String monto, String descripcion) {
        String desc = descripcion == null ? "" : ",\"descripcion\":\"" + descripcion + "\"";
        return "{\"cuentaOrigen\":\"" + origen + "\",\"cuentaInscritaId\":\"" + cuentaId + "\",\"monto\":\""
                + monto + "\"" + desc + "}";
    }

    protected ResultActions transferir(String cliente, String clave, String cuerpo) throws Exception {
        var req = post("/v1/transferencias").contentType(MediaType.APPLICATION_JSON).content(cuerpo);
        if (cliente != null) {
            req.header("X-Cliente-Id", cliente);
        }
        if (clave != null) {
            req.header("Idempotency-Key", clave);
        }
        return mvc.perform(req);
    }

    /** Transferencia válida de C-1001 a CI-01 con una clave nueva. */
    protected ResultActions transferirC1001(String monto) throws Exception {
        return transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", monto, null));
    }

    protected ResultActions listar(String cliente) throws Exception {
        return mvc.perform(get("/v1/cuentas-inscritas").header("X-Cliente-Id", cliente));
    }

    protected long contarTransferencias() {
        return jdbc.queryForObject("select count(*) from transferencia", Long.class);
    }
}
