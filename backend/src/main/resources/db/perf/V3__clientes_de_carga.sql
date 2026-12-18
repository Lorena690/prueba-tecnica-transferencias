-- SOLO para la medición de rendimiento (perfil "perf"): 500 clientes sintéticos con una cuenta activa cada uno.
-- Repartir la carga entre clientes es realista (cada cliente tiene su propio tope) y evita que el tope de un
-- único cliente de prueba rechace todo.
INSERT INTO cuenta_inscrita (id, cliente_id, alias, banco, tipo, numero, estado, inscrita_en)
SELECT 'CI-P' || lpad(n::text, 4, '0'), 'C-P' || lpad(n::text, 4, '0'), 'Carga', 'Banco Cordillera', 'AHORROS',
       lpad((9000000000 + n)::text, 10, '0'), 'ACTIVA', '2025-01-01T00:00:00Z'
FROM generate_series(1, 500) AS n;
