package co.cordillera.transferencias.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Cuerpo uniforme de todos los errores. "codigo" es estable (el front decide con él, no con el texto). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorApi(String codigo, String mensaje, List<CampoInvalido> errores, String topeDisponible) {

    public record CampoInvalido(String campo, String motivo) {
    }
}
