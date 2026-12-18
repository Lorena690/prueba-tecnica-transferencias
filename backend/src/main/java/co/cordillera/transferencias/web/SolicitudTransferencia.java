package co.cordillera.transferencias.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de POST /v1/transferencias. El monto llega como CADENA para no pasar nunca por un double.
 * El front aplica exactamente las mismas reglas (ver validadores.ts).
 */
public record SolicitudTransferencia(
        @NotBlank(message = "La cuenta de origen es obligatoria")
        @Pattern(regexp = "^[A-Z]{2}-[0-9]{8}$", message = "La cuenta de origen no tiene un formato válido")
        String cuentaOrigen,

        @NotBlank(message = "La cuenta destino es obligatoria")
        @Size(max = 20, message = "La cuenta destino no es válida")
        String cuentaInscritaId,

        @NotBlank(message = "El monto es obligatorio")
        @Pattern(regexp = MONTO_REGEX, message = "El monto debe tener solo dígitos y hasta 2 decimales con punto (ej. 1250000.50)")
        @MontoMinimo
        String monto,

        @Size(max = 30, message = "La descripción admite máximo 30 caracteres")
        @Pattern(regexp = "^[\\p{L}\\p{N} ]*$", message = "La descripción solo admite letras, números y espacios")
        String descripcion) {

    static final String MONTO_REGEX = "^[0-9]{1,10}(\\.[0-9]{1,2})?$";
    static final java.util.regex.Pattern PATRON_MONTO = java.util.regex.Pattern.compile(MONTO_REGEX);
}
