import { HttpInterceptorFn } from '@angular/common/http';
import { CLIENTE_SIMULADO } from './sesion';

/** Simula lo que haría la pasarela: añadir el cliente autenticado a cada llamada a la API. */
export const clienteInterceptor: HttpInterceptorFn = (req, next) =>
  next(req.clone({ setHeaders: { 'X-Cliente-Id': CLIENTE_SIMULADO } }));
