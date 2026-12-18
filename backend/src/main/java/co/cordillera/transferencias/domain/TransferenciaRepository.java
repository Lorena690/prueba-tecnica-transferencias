package co.cordillera.transferencias.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransferenciaRepository extends JpaRepository<Transferencia, String> {

    Optional<Transferencia> findByClienteIdAndClaveIdempotencia(String clienteId, UUID claveIdempotencia);

    @Query("""
            select coalesce(sum(t.monto), 0) from Transferencia t
            where t.clienteId = :cliente and t.estado in :estados
              and t.creadaEn >= :desde and t.creadaEn < :hasta""")
    BigDecimal sumarMontos(@Param("cliente") String cliente,
                           @Param("estados") Collection<EstadoTransferencia> estados,
                           @Param("desde") Instant desde,
                           @Param("hasta") Instant hasta);

    @Query(value = "select nextval('transferencia_seq')", nativeQuery = true)
    long siguienteNumero();
}
