package co.cordillera.transferencias.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CuentaInscritaRepository extends JpaRepository<CuentaInscrita, String> {

    List<CuentaInscrita> findByClienteIdOrderByIdAsc(String clienteId);

    /** Filtrar por cliente en la consulta hace imposible acceder a la cuenta de otro cliente. */
    Optional<CuentaInscrita> findByIdAndClienteId(String id, String clienteId);
}
