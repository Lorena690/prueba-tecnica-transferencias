-- Datos semilla de la prueba (sección 4.1). Fechas en UTC.

INSERT INTO cuenta_inscrita (id, cliente_id, alias, banco, tipo, numero, estado, inscrita_en) VALUES
 ('CI-01', 'C-1001', 'Arriendo',  'Banco Cordillera', 'AHORROS',   '0012004821', 'ACTIVA',    '2025-11-02T15:10:00Z'),
 ('CI-02', 'C-1001', 'Mamá',      'Banco del Valle',  'AHORROS',   '3001877712', 'ACTIVA',    '2026-01-20T22:45:00Z'),
 ('CI-03', 'C-1001', 'Taller',    'Banco del Valle',  'CORRIENTE', '4410093355', 'BLOQUEADA', '2025-08-14T13:00:00Z'),
 ('CI-04', 'C-2002', 'Proveedor', 'Banco Cordillera', 'CORRIENTE', '0098112460', 'ACTIVA',    '2026-02-01T16:30:00Z');

-- hash_solicitud = sha256(origen|cuentaInscrita|monto|descripcion), igual que la clase HashSolicitud en Java.
INSERT INTO transferencia (id, cliente_id, cuenta_origen, cuenta_inscrita_id, monto, descripcion, estado,
                           clave_idempotencia, hash_solicitud, creada_en)
SELECT v.id, v.cliente, v.origen, v.inscrita, v.monto, v.descripcion, v.estado, v.clave::uuid,
       encode(sha256(convert_to(v.origen || '|' || v.inscrita || '|' || v.monto::text || '|' || v.descripcion, 'UTF8')), 'hex'),
       v.creada::timestamptz
FROM (VALUES
 ('T-9001', 'C-1001', 'AH-55120034', 'CI-02', 1200000.00::numeric(12,2), 'Mercado',        'APLICADA',  '0b6f2c1e-6a51-4c3e-9a0d-1f2e3d4c5b01', '2026-03-10T04:40:00Z'),
 ('T-9002', 'C-1001', 'AH-55120034', 'CI-01', 2500000.00::numeric(12,2), 'Arriendo marzo', 'PENDIENTE', '5d1a7e22-3f0c-4b8e-8c11-7e6d5c4b3a02', '2026-03-10T14:05:00Z'),
 ('T-9003', 'C-1001', 'AH-55120034', 'CI-02',  900000.00::numeric(12,2), 'Cuota',          'RECHAZADA', '9e8d7c6b-5a49-4382-a1b0-c9d8e7f6a503', '2026-03-10T14:20:00Z'),
 ('T-9004', 'C-2002', 'AH-77013390', 'CI-04',  400000.00::numeric(12,2), 'Factura 118',    'APLICADA',  '1a2b3c4d-5e6f-4071-8293-a4b5c6d7e804', '2026-03-10T15:30:00Z')
) AS v(id, cliente, origen, inscrita, monto, descripcion, estado, clave, creada);
