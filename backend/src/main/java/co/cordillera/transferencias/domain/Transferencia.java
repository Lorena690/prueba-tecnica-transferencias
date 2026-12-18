package co.cordillera.transferencias.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transferencia")
public class Transferencia {

    @Id
    private String id;
    private String clienteId;
    private String cuentaOrigen;
    private String cuentaInscritaId;
    private BigDecimal monto;
    private String descripcion;
    @Enumerated(EnumType.STRING)
    private EstadoTransferencia estado;
    private UUID claveIdempotencia;
    private String hashSolicitud;
    private BigDecimal topeDisponible;
    private Instant creadaEn;

    protected Transferencia() {
    }

    public Transferencia(String id, String clienteId, String cuentaOrigen, String cuentaInscritaId,
                         BigDecimal monto, String descripcion, UUID claveIdempotencia,
                         String hashSolicitud, BigDecimal topeDisponible, Instant creadaEn) {
        this.id = id;
        this.clienteId = clienteId;
        this.cuentaOrigen = cuentaOrigen;
        this.cuentaInscritaId = cuentaInscritaId;
        this.monto = monto;
        this.descripcion = descripcion;
        this.estado = EstadoTransferencia.PENDIENTE; // la compensación (fuera de este corte) la aplica o rechaza
        this.claveIdempotencia = claveIdempotencia;
        this.hashSolicitud = hashSolicitud;
        this.topeDisponible = topeDisponible;
        this.creadaEn = creadaEn;
    }

    public String getId() { return id; }
    public String getClienteId() { return clienteId; }
    public String getCuentaOrigen() { return cuentaOrigen; }
    public String getCuentaInscritaId() { return cuentaInscritaId; }
    public BigDecimal getMonto() { return monto; }
    public String getDescripcion() { return descripcion; }
    public EstadoTransferencia getEstado() { return estado; }
    public UUID getClaveIdempotencia() { return claveIdempotencia; }
    public String getHashSolicitud() { return hashSolicitud; }
    public BigDecimal getTopeDisponible() { return topeDisponible; }
    public Instant getCreadaEn() { return creadaEn; }
}
