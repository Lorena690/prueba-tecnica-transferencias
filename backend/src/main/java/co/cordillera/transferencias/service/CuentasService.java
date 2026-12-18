package co.cordillera.transferencias.service;

import co.cordillera.transferencias.domain.CuentaInscrita;
import co.cordillera.transferencias.domain.CuentaInscritaRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CuentasService {

    public record Consulta(List<CuentaInscrita> cuentas, BigDecimal topeDisponible) {
    }

    private final CuentaInscritaRepository cuentas;
    private final TopeDiario tope;

    public CuentasService(CuentaInscritaRepository cuentas, TopeDiario tope) {
        this.cuentas = cuentas;
        this.tope = tope;
    }

    @Transactional(readOnly = true)
    public Consulta consultar(String clienteId) {
        return new Consulta(cuentas.findByClienteIdOrderByIdAsc(clienteId), tope.disponible(clienteId));
    }
}
