package co.cordillera.transferencias.service;

/**
 * Punto de extensión: cada regla de negocio sobre una transferencia nueva es un bean que implementa esta interfaz.
 * {@link TransferenciaService} ejecuta todas, en el orden de {@code @Order}, y la primera que lance
 * {@link ReglaNegocioException} rechaza la solicitud. Ver GUIA-EXTENSION.md.
 */
public interface ReglaTransferencia {
    void validar(ContextoTransferencia contexto);
}
