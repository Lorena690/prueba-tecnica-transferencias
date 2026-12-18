package co.cordillera.transferencias.service;

import co.cordillera.transferencias.domain.CuentaInscrita;
import co.cordillera.transferencias.domain.CuentaInscritaRepository;
import co.cordillera.transferencias.domain.Transferencia;
import co.cordillera.transferencias.domain.TransferenciaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCallback;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferenciaService {

    public record Resultado(Transferencia transferencia, boolean repetida, BigDecimal topeDisponible) {
    }

    private final TransferenciaRepository transferencias;
    private final CuentaInscritaRepository cuentas;
    private final TopeDiario tope;
    private final List<ReglaTransferencia> reglas;
    private final JdbcTemplate jdbc;
    private final Clock reloj;

    public TransferenciaService(TransferenciaRepository transferencias, CuentaInscritaRepository cuentas,
                                TopeDiario tope, List<ReglaTransferencia> reglas, JdbcTemplate jdbc, Clock reloj) {
        this.transferencias = transferencias;
        this.cuentas = cuentas;
        this.tope = tope;
        this.reglas = reglas;
        this.jdbc = jdbc;
        this.reloj = reloj;
    }

    /**
     * Crea una transferencia PENDIENTE de forma idempotente.
     *
     * <p>Todo ocurre en una transacción que primero toma un candado por cliente. Eso serializa las solicitudes
     * concurrentes de un mismo cliente, y con ello (a) dos POST simultáneos no pueden pasarse del tope, y
     * (b) dos POST con la misma clave no pueden crear dos filas. La restricción UNIQUE (cliente, clave) queda
     * como última red de seguridad.
     */
    @Transactional
    public Resultado crear(String clienteId, UUID clave, String cuentaOrigen, String cuentaInscritaId,
                           BigDecimal monto, String descripcion) {
        bloquearCliente(clienteId);
        String hash = HashSolicitud.de(cuentaOrigen, cuentaInscritaId, monto, descripcion);

        // 1. ¿Es una repetición? Se resuelve antes que cualquier regla: repetir devuelve la respuesta original
        //    aunque hoy el tope ya esté agotado o la cuenta se haya bloqueado.
        Optional<Transferencia> previa = transferencias.findByClienteIdAndClaveIdempotencia(clienteId, clave);
        if (previa.isPresent()) {
            if (!previa.get().getHashSolicitud().equals(hash)) {
                throw new ReglaNegocioException(HttpStatus.UNPROCESSABLE_ENTITY, "CLAVE_REUTILIZADA",
                        "La Idempotency-Key ya se usó con una solicitud distinta.");
            }
            // Respuesta original: el tope guardado al crearla (los datos semilla no lo tienen: se calcula hoy).
            BigDecimal topeOriginal = previa.get().getTopeDisponible() != null
                    ? previa.get().getTopeDisponible()
                    : tope.disponible(clienteId, reloj.instant());
            return new Resultado(previa.get(), true, topeOriginal);
        }

        // 2. La cuenta destino debe existir y ser del cliente (404 igual para "no existe" y "es de otro").
        CuentaInscrita cuenta = cuentas.findByIdAndClienteId(cuentaInscritaId, clienteId)
                .orElseThrow(() -> new ReglaNegocioException(HttpStatus.NOT_FOUND, "CUENTA_NO_ENCONTRADA",
                        "La cuenta inscrita no existe."));
        if (!cuenta.estaActiva()) {
            throw new ReglaNegocioException(HttpStatus.CONFLICT, "CUENTA_BLOQUEADA",
                    "La cuenta inscrita está bloqueada.");
        }

        // 3. Reglas de negocio enchufables (tope diario, ...).
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.SECONDS);
        reglas.forEach(r -> r.validar(new ContextoTransferencia(clienteId, cuenta, monto, ahora)));

        // 4. Persistir. El tope restante se calcula antes de insertar: disponible - monto.
        BigDecimal topeRestante = tope.disponible(clienteId, ahora).subtract(monto);
        String id = "T-" + transferencias.siguienteNumero();
        Transferencia nueva = new Transferencia(id, clienteId, cuentaOrigen, cuentaInscritaId, monto, descripcion,
                clave, hash, topeRestante, ahora);
        return new Resultado(transferencias.saveAndFlush(nueva), false, topeRestante);
    }

    private void bloquearCliente(String clienteId) {
        // Candado de aviso de Postgres, atado a la transacción: se libera solo al hacer commit o rollback.
        jdbc.execute("select pg_advisory_xact_lock(hashtextextended(?, 0))", (PreparedStatementCallback<Void>) ps -> {
            ps.setString(1, clienteId);
            ps.execute();
            return null;
        });
    }
}
