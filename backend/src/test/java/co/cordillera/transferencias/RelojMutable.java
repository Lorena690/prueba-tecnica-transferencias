package co.cordillera.transferencias;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Reloj de prueba que se puede mover. Por defecto: 2026-03-10T15:00:00Z (el ejemplo del contrato). */
public class RelojMutable extends Clock {

    public static final Instant INICIAL = Instant.parse("2026-03-10T15:00:00Z");
    private volatile Instant ahora = INICIAL;

    public void fijar(String instante) {
        this.ahora = Instant.parse(instante);
    }

    public void reiniciar() {
        this.ahora = INICIAL;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return ahora;
    }
}
