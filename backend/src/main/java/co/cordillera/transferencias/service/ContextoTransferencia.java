package co.cordillera.transferencias.service;

import co.cordillera.transferencias.domain.CuentaInscrita;
import java.math.BigDecimal;
import java.time.Instant;

/** Datos que una regla necesita para decidir. Ya validados (formato, cuenta propia y activa). */
public record ContextoTransferencia(String clienteId, CuentaInscrita cuentaDestino, BigDecimal monto, Instant ahora) {
}
