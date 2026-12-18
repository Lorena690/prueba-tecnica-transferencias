package co.cordillera.transferencias.service;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;

/** Rechazo por una regla de negocio. Lleva el HTTP status del contrato y un código estable para el front. */
public class ReglaNegocioException extends RuntimeException {

    private final HttpStatus status;
    private final String codigo;
    private final BigDecimal topeDisponible;

    public ReglaNegocioException(HttpStatus status, String codigo, String mensaje, BigDecimal topeDisponible) {
        super(mensaje);
        this.status = status;
        this.codigo = codigo;
        this.topeDisponible = topeDisponible;
    }

    public ReglaNegocioException(HttpStatus status, String codigo, String mensaje) {
        this(status, codigo, mensaje, null);
    }

    public HttpStatus getStatus() { return status; }
    public String getCodigo() { return codigo; }
    public BigDecimal getTopeDisponible() { return topeDisponible; }
}
