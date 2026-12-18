package co.cordillera.transferencias.service;

import co.cordillera.transferencias.domain.EstadoTransferencia;
import co.cordillera.transferencias.domain.TransferenciaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Component;

/** Calcula el tope disponible de un cliente en el "día de tope" (día calendario en hora de Colombia). */
@Component
public class TopeDiario {

    public static final BigDecimal TOPE = new BigDecimal("3000000.00");
    /** UTC-5 todo el año, sin horario de verano. */
    public static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    private final TransferenciaRepository transferencias;
    private final Clock reloj;

    public TopeDiario(TransferenciaRepository transferencias, Clock reloj) {
        this.transferencias = transferencias;
        this.reloj = reloj;
    }

    public BigDecimal disponible(String clienteId) {
        return disponible(clienteId, reloj.instant());
    }

    public BigDecimal disponible(String clienteId, Instant ahora) {
        ZonedDateTime enColombia = ahora.atZone(ZONA_COLOMBIA);
        Instant desde = enColombia.toLocalDate().atStartOfDay(ZONA_COLOMBIA).toInstant();
        Instant hasta = enColombia.toLocalDate().plusDays(1).atStartOfDay(ZONA_COLOMBIA).toInstant();
        BigDecimal usado = transferencias.sumarMontos(clienteId, EstadoTransferencia.CUENTAN_PARA_TOPE, desde, hasta);
        return TOPE.subtract(usado).setScale(2);
    }
}
