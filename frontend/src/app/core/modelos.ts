export interface CuentaInscrita {
  id: string;
  alias: string;
  banco: string;
  tipo: 'AHORROS' | 'CORRIENTE';
  numeroEnmascarado: string; // "XXXXXX4821": el número completo nunca llega al navegador
  estado: 'ACTIVA' | 'BLOQUEADA';
}

export interface RespuestaCuentas {
  cuentas: CuentaInscrita[];
  topeDisponible: string;
}

export interface SolicitudTransferencia {
  cuentaOrigen: string;
  cuentaInscritaId: string;
  monto: string;
  descripcion?: string;
}

export interface RespuestaTransferencia {
  id: string;
  estado: 'PENDIENTE' | 'APLICADA' | 'RECHAZADA';
  monto: string;
  topeDisponible: string;
  creadaEn: string;
}

export interface ErrorApi {
  codigo: string;
  mensaje: string;
  errores?: { campo: string; motivo: string }[];
  topeDisponible?: string;
}
