import { AbstractControl, ValidationErrors } from '@angular/forms';
import { parseMontoCO } from './monto';

/** Mismas reglas que el servidor para la descripción (opcional, máx. 30, letras/números/espacios). */
export const DESCRIPCION_MAX = 30;
const PATRON_DESCRIPCION = /^[\p{L}\p{N} ]*$/u;

export const MENSAJES = {
  origenRequerido: 'Selecciona la cuenta de origen',
  destinoRequerido: 'Selecciona la cuenta destino',
  descripcionLarga: `La descripción admite máximo ${DESCRIPCION_MAX} caracteres`,
  descripcionCaracteres: 'La descripción solo admite letras, números y espacios',
} as const;

export function montoValidator(control: AbstractControl<string>): ValidationErrors | null {
  const r = parseMontoCO(control.value ?? '');
  return r.ok ? null : { monto: r.motivo };
}

export function descripcionValidator(control: AbstractControl<string>): ValidationErrors | null {
  const valor = control.value ?? '';
  if (valor.length > DESCRIPCION_MAX) {
    return { descripcion: MENSAJES.descripcionLarga };
  }
  return PATRON_DESCRIPCION.test(valor) ? null : { descripcion: MENSAJES.descripcionCaracteres };
}
