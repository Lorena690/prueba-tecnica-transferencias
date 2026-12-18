package co.cordillera.transferencias.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** El reloj se inyecta (no se llama a Instant.now()) para poder fijar la hora en las pruebas. */
@Configuration
public class RelojConfig {
    @Bean
    Clock reloj() {
        return Clock.systemUTC();
    }
}
