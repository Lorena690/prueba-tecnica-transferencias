import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, timeout } from 'rxjs';
import { RespuestaCuentas, RespuestaTransferencia, SolicitudTransferencia } from './modelos';

/** Pasado este tiempo sin respuesta el resultado es DESCONOCIDO (el servidor puede haber creado la transferencia). */
export const TIEMPO_ESPERA_MS = 10_000;

@Injectable({ providedIn: 'root' })
export class TransferenciasApi {
  private readonly http = inject(HttpClient);

  cuentas(): Observable<RespuestaCuentas> {
    return this.http.get<RespuestaCuentas>('/v1/cuentas-inscritas').pipe(timeout(TIEMPO_ESPERA_MS));
  }

  transferir(solicitud: SolicitudTransferencia, claveIdempotencia: string): Observable<RespuestaTransferencia> {
    return this.http
      .post<RespuestaTransferencia>('/v1/transferencias', solicitud, {
        headers: { 'Idempotency-Key': claveIdempotencia },
      })
      .pipe(timeout(TIEMPO_ESPERA_MS));
  }
}
