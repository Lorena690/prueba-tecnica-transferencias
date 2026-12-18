package co.cordillera.transferencias.web;

import co.cordillera.transferencias.domain.Transferencia;
import java.math.BigDecimal;
import java.time.Instant;

public record RespuestaTransferencia(String id, String estado, String monto, String topeDisponible, Instant creadaEn) {

    static RespuestaTransferencia de(Transferencia t, BigDecimal topeDisponible) {
        return new RespuestaTransferencia(t.getId(), t.getEstado().name(), t.getMonto().toPlainString(),
                topeDisponible.toPlainString(), t.getCreadaEn());
    }
}
