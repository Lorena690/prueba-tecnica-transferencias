/**
 * Montos en pesos colombianos SIN aritmética de punto flotante: todo se maneja como texto y como BigInt (centavos).
 * Las reglas son las mismas del servidor (SolicitudTransferencia.java): hasta 10 dígitos enteros, 2 decimales, mínimo 1.000,00.
 */

export const MONTO_MINIMO_CENTAVOS = 100000n; // 1.000,00
export const MAX_ENTEROS = 10;

export type ResultadoMonto =
  | { ok: true; valor: string; centavos: bigint } // valor: "1250000.50", listo para el contrato de la API
  | { ok: false; motivo: string };

const MENSAJE_FORMATO =
  'Escribe el monto con punto de miles y coma decimal, por ejemplo 1.250.000,50';

/**
 * Interpreta el texto tal como el cliente lo escribe o lo pega: "1.250.000,50", "$ 1.250.000", "1250000,5", "COP 5.000".
 *
 * Solo acepta el formato colombiano. A propósito RECHAZA "1250.50" (punto decimal estilo EE. UU.): "1.250" significa
 * mil doscientos cincuenta pesos, y interpretarlo como 1,25 sería un error de 1000x en dinero.
 */
export function parseMontoCO(texto: string): ResultadoMonto {
  // Quita símbolo, "COP", espacios (incluidos los no separables que pegan los chats) y caracteres invisibles.
  const limpio = texto
    .replace(/[\s\u00A0\u200B-\u200D\uFEFF]/g, '')
    .replace(/^\$/, '')
    .replace(/^COP/i, '')
    .replace(/^\$/, '');

  if (limpio === '') {
    return { ok: false, motivo: 'El monto es obligatorio' };
  }
  if (limpio.startsWith('-')) {
    return { ok: false, motivo: 'El monto no puede ser negativo' };
  }

  const partes = limpio.split(',');
  if (partes.length > 2) {
    return { ok: false, motivo: MENSAJE_FORMATO };
  }
  const [parteEntera, parteDecimal = ''] = partes;

  const enteraValida = /^\d+$/.test(parteEntera) || /^\d{1,3}(\.\d{3})+$/.test(parteEntera);
  if (!enteraValida || (partes.length === 2 && !/^\d{1,2}$/.test(parteDecimal))) {
    return { ok: false, motivo: MENSAJE_FORMATO };
  }

  const enteros = parteEntera.replace(/\./g, '').replace(/^0+(?=\d)/, '');
  if (enteros.length > MAX_ENTEROS) {
    return { ok: false, motivo: `El monto admite máximo ${MAX_ENTEROS} dígitos enteros` };
  }

  const decimales = parteDecimal.padEnd(2, '0');
  const centavos = BigInt(enteros) * 100n + BigInt(decimales);
  if (centavos < MONTO_MINIMO_CENTAVOS) {
    return { ok: false, motivo: 'El monto mínimo por transferencia es $ 1.000,00' };
  }
  return { ok: true, valor: `${enteros}.${decimales}`, centavos };
}

/** "1250000.50" -> "1.250.000,50" (para mostrar). Opera sobre el texto, nunca sobre un number. */
export function formatearCOP(valor: string): string {
  const [enteros, decimales = '00'] = valor.split('.');
  const conPuntos = enteros.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${conPuntos},${decimales.padEnd(2, '0')}`;
}

/** Compara dos montos del contrato ("500000.00") sin pasar por number. */
export function aCentavos(valor: string): bigint {
  const [enteros, decimales = ''] = valor.split('.');
  return BigInt(enteros) * 100n + BigInt(decimales.padEnd(2, '0').slice(0, 2));
}
