package co.cordillera.transferencias.web;

import java.util.regex.Pattern;

/**
 * El cliente autenticado llega en X-Cliente-Id, puesto por la pasarela tras validar la sesión (aquí se simula).
 * Nunca se toma el cliente del cuerpo ni de la URL.
 */
final class ClienteAutenticado {

    private static final Pattern FORMATO = Pattern.compile("^C-[0-9]{1,10}$|^C-P[0-9]{4}$");

    private ClienteAutenticado() {
    }

    static String requerir(String encabezado) {
        if (encabezado == null || !FORMATO.matcher(encabezado).matches()) {
            throw new NoAutenticadoException();
        }
        return encabezado;
    }

    static class NoAutenticadoException extends RuntimeException {
    }
}
