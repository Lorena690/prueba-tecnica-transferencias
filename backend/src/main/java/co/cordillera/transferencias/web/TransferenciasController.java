package co.cordillera.transferencias.web;

import co.cordillera.transferencias.service.TransferenciaService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/transferencias")
public class TransferenciasController {

    private final TransferenciaService servicio;

    public TransferenciasController(TransferenciaService servicio) {
        this.servicio = servicio;
    }

    @PostMapping
    public ResponseEntity<RespuestaTransferencia> crear(
            @RequestHeader(value = "X-Cliente-Id", required = false) String clienteHeader,
            @RequestHeader(value = "Idempotency-Key", required = false) String claveHeader,
            @Valid @RequestBody SolicitudTransferencia solicitud) {
        String cliente = ClienteAutenticado.requerir(clienteHeader);
        UUID clave = ApiExceptionHandler.claveValida(claveHeader);

        String descripcion = solicitud.descripcion() == null || solicitud.descripcion().isBlank()
                ? null : solicitud.descripcion().strip();
        BigDecimal monto = new BigDecimal(solicitud.monto()).setScale(2);

        TransferenciaService.Resultado r = servicio.crear(cliente, clave, solicitud.cuentaOrigen(),
                solicitud.cuentaInscritaId(), monto, descripcion);

        // Repetición: 200 con la respuesta original. Primera vez: 201.
        HttpStatus status = r.repetida() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header("Idempotent-Replayed", String.valueOf(r.repetida()))
                .body(RespuestaTransferencia.de(r.transferencia(), r.topeDisponible()));
    }
}
