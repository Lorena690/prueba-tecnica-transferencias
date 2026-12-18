package co.cordillera.transferencias.web;

import co.cordillera.transferencias.domain.CuentaInscrita;
import java.util.List;

/** Solo expone el número enmascarado: el número completo no existe en ningún DTO. */
public record RespuestaCuentas(List<CuentaDto> cuentas, String topeDisponible) {

    public record CuentaDto(String id, String alias, String banco, String tipo, String numeroEnmascarado,
                            String estado) {
        static CuentaDto de(CuentaInscrita c) {
            return new CuentaDto(c.getId(), c.getAlias(), c.getBanco(), c.getTipo().name(),
                    c.numeroEnmascarado(), c.getEstado().name());
        }
    }
}
