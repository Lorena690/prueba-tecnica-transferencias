package co.cordillera.transferencias.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Huella del cuerpo normalizado. La migración V2 calcula lo mismo en SQL para los datos semilla. */
final class HashSolicitud {

    private HashSolicitud() {
    }

    static String de(String cuentaOrigen, String cuentaInscritaId, BigDecimal monto, String descripcion) {
        String texto = String.join("|", cuentaOrigen, cuentaInscritaId, monto.toPlainString(),
                descripcion == null ? "" : descripcion);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
