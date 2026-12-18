package co.cordillera.transferencias.domain;

import java.util.List;

public enum EstadoTransferencia {
    PENDIENTE, APLICADA, RECHAZADA;

    /** Estados que suman al tope diario (las RECHAZADA no suman). */
    public static final List<EstadoTransferencia> CUENTAN_PARA_TOPE = List.of(PENDIENTE, APLICADA);
}
