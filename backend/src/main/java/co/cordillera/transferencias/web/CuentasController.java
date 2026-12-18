package co.cordillera.transferencias.web;

import co.cordillera.transferencias.service.CuentasService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/cuentas-inscritas")
public class CuentasController {

    private final CuentasService servicio;

    public CuentasController(CuentasService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public RespuestaCuentas listar(@RequestHeader(value = "X-Cliente-Id", required = false) String clienteHeader) {
        String cliente = ClienteAutenticado.requerir(clienteHeader);
        CuentasService.Consulta consulta = servicio.consultar(cliente);
        return new RespuestaCuentas(
                consulta.cuentas().stream().map(RespuestaCuentas.CuentaDto::de).toList(),
                consulta.topeDisponible().toPlainString());
    }
}
