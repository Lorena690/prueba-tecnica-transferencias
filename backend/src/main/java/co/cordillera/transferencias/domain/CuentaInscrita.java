package co.cordillera.transferencias.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "cuenta_inscrita")
public class CuentaInscrita {

    @Id
    private String id;
    private String clienteId;
    private String alias;
    private String banco;
    @Enumerated(EnumType.STRING)
    private TipoCuenta tipo;
    /** Número completo. Solo existe dentro del servidor: ningún DTO, log ni toString lo expone. */
    private String numero;
    @Enumerated(EnumType.STRING)
    private EstadoCuenta estado;
    private Instant inscritaEn;

    protected CuentaInscrita() {
    }

    public String getId() { return id; }
    public String getClienteId() { return clienteId; }
    public String getAlias() { return alias; }
    public String getBanco() { return banco; }
    public TipoCuenta getTipo() { return tipo; }
    public EstadoCuenta getEstado() { return estado; }
    public Instant getInscritaEn() { return inscritaEn; }

    public boolean estaActiva() {
        return estado == EstadoCuenta.ACTIVA;
    }

    /** Únicos 4 dígitos que salen del servidor: "0012004821" -> "XXXXXX4821". */
    public String numeroEnmascarado() {
        int visibles = Math.min(4, numero.length());
        return "X".repeat(numero.length() - visibles) + numero.substring(numero.length() - visibles);
    }

    @Override
    public String toString() {
        return "CuentaInscrita[" + id + ", " + numeroEnmascarado() + "]";
    }
}
