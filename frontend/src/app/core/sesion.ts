/**
 * Sesión SIMULADA. En producción la pasarela del banco valida la sesión y pone X-Cliente-Id;
 * el front no decide quién es el cliente. Las cuentas de origen vendrían de otro servicio (fuera de este corte).
 */
export const CLIENTE_SIMULADO = 'C-1001';

export interface CuentaOrigen {
  clave: string; // identificador interno del <option>; el número real no se pone en el DOM
  etiqueta: string; // lo que ve el cliente: solo los últimos 4 dígitos
  numero: string; // se envía en el POST (el contrato lo exige)
}

export const CUENTAS_ORIGEN: CuentaOrigen[] = [
  { clave: 'origen-1', etiqueta: 'Cuenta de ahorros terminada en 0034', numero: 'AH-55120034' },
];
