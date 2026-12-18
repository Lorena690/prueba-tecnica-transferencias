package co.cordillera.transferencias.service;

import java.math.BigDecimal;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@Order(10)
public class ReglaTopeDiario implements ReglaTransferencia {

    private final TopeDiario tope;

    public ReglaTopeDiario(TopeDiario tope) {
        this.tope = tope;
    }

    @Override
    public void validar(ContextoTransferencia c) {
        BigDecimal disponible = tope.disponible(c.clienteId(), c.ahora());
        if (c.monto().compareTo(disponible) > 0) {
            throw new ReglaNegocioException(HttpStatus.UNPROCESSABLE_ENTITY, "TOPE_EXCEDIDO",
                    "El monto supera el tope diario disponible.", disponible);
        }
    }
}
