-- Esquema del corte de transferencias a cuentas inscritas.
-- Montos: NUMERIC(12,2) (10 enteros + 2 decimales, igual que el patrón del contrato). Nunca float.

CREATE TABLE cuenta_inscrita (
    id          VARCHAR(20)  PRIMARY KEY,
    cliente_id  VARCHAR(20)  NOT NULL,
    alias       VARCHAR(50)  NOT NULL,
    banco       VARCHAR(60)  NOT NULL,
    tipo        VARCHAR(10)  NOT NULL CHECK (tipo IN ('AHORROS', 'CORRIENTE')),
    numero      VARCHAR(20)  NOT NULL,   -- número completo: NUNCA sale del servidor
    estado      VARCHAR(10)  NOT NULL CHECK (estado IN ('ACTIVA', 'BLOQUEADA')),
    inscrita_en TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_cuenta_inscrita_cliente ON cuenta_inscrita (cliente_id);

-- Los ids de las transferencias nuevas siguen la serie T-<n>; las semilla llegan hasta T-9004.
CREATE SEQUENCE transferencia_seq START 10051;

CREATE TABLE transferencia (
    id                 VARCHAR(20)   PRIMARY KEY,
    cliente_id         VARCHAR(20)   NOT NULL,
    cuenta_origen      VARCHAR(20)   NOT NULL,
    cuenta_inscrita_id VARCHAR(20)   NOT NULL REFERENCES cuenta_inscrita (id),
    monto              NUMERIC(12,2) NOT NULL CHECK (monto >= 1000.00),
    descripcion        VARCHAR(30),
    estado             VARCHAR(10)   NOT NULL CHECK (estado IN ('PENDIENTE', 'APLICADA', 'RECHAZADA')),
    clave_idempotencia UUID          NOT NULL,
    -- SHA-256 del cuerpo normalizado: permite distinguir una repetición legítima de una clave mal reutilizada.
    hash_solicitud     VARCHAR(64)   NOT NULL,
    -- topeDisponible devuelto en la respuesta original (para repetirla idéntica). Nulo en datos antiguos.
    tope_disponible    NUMERIC(12,2),
    creada_en          TIMESTAMPTZ   NOT NULL,
    -- LA garantía de idempotencia: persistente, sin capacidad máxima, común a todas las instancias.
    CONSTRAINT uq_transferencia_idempotencia UNIQUE (cliente_id, clave_idempotencia)
);
-- Consulta del tope diario: por cliente y rango de fecha; INCLUDE permite resolverla solo con el índice.
CREATE INDEX ix_transferencia_tope ON transferencia (cliente_id, creada_en) INCLUDE (monto, estado);
