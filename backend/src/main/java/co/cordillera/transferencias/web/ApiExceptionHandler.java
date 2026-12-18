package co.cordillera.transferencias.web;

import co.cordillera.transferencias.service.ReglaNegocioException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    /** Valida el encabezado Idempotency-Key (UUID). Lanza el mismo 400 que el resto de datos inválidos. */
    static UUID claveValida(String valor) {
        try {
            if (valor != null) {
                return UUID.fromString(valor);
            }
        } catch (IllegalArgumentException ignorado) {
            // cae al error de abajo
        }
        throw new DatosInvalidosException(List.of(
                new ErrorApi.CampoInvalido("Idempotency-Key", "Es obligatoria y debe ser un UUID")));
    }

    static class DatosInvalidosException extends RuntimeException {
        final List<ErrorApi.CampoInvalido> errores;

        DatosInvalidosException(List<ErrorApi.CampoInvalido> errores) {
            this.errores = errores;
        }
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorApi> cuerpoInvalido(MethodArgumentNotValidException e) {
        List<ErrorApi.CampoInvalido> errores = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new ErrorApi.CampoInvalido(f.getField(), f.getDefaultMessage()))
                .distinct()
                .toList();
        return datosInvalidos(errores);
    }

    @ExceptionHandler(DatosInvalidosException.class)
    ResponseEntity<ErrorApi> datosInvalidos(DatosInvalidosException e) {
        return datosInvalidos(e.errores);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorApi> jsonIlegible(HttpMessageNotReadableException e) {
        return datosInvalidos(List.of(new ErrorApi.CampoInvalido("cuerpo", "El cuerpo no es un JSON válido")));
    }

    @ExceptionHandler(ClienteAutenticado.NoAutenticadoException.class)
    ResponseEntity<ErrorApi> noAutenticado() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorApi("NO_AUTENTICADO", "Falta o es inválido el encabezado X-Cliente-Id.", null, null));
    }

    @ExceptionHandler(ReglaNegocioException.class)
    ResponseEntity<ErrorApi> reglaNegocio(ReglaNegocioException e) {
        String tope = e.getTopeDisponible() == null ? null : e.getTopeDisponible().toPlainString();
        return ResponseEntity.status(e.getStatus()).body(new ErrorApi(e.getCodigo(), e.getMessage(), null, tope));
    }

    private ResponseEntity<ErrorApi> datosInvalidos(List<ErrorApi.CampoInvalido> errores) {
        return ResponseEntity.badRequest()
                .body(new ErrorApi("DATOS_INVALIDOS", "Hay datos inválidos en la solicitud.", errores, null));
    }
}
