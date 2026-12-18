import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TimeoutError } from 'rxjs';
import { CuentaInscrita, ErrorApi, RespuestaTransferencia, SolicitudTransferencia } from '../core/modelos';
import { aCentavos, formatearCOP, parseMontoCO } from '../core/monto';
import { CUENTAS_ORIGEN } from '../core/sesion';
import { TransferenciasApi } from '../core/transferencias-api';
import { DESCRIPCION_MAX, MENSAJES, descripcionValidator, montoValidator } from '../core/validadores';

type Carga = 'cargando' | 'error' | 'listo';
/** inactivo → enviando → (exito | incierto | rechazo vuelve a inactivo). */
type Envio = 'inactivo' | 'enviando' | 'incierto' | 'exito';
type Campo = 'origen' | 'destino' | 'monto' | 'descripcion';

const IDS: Record<Campo, string> = {
  origen: 'campo-origen',
  destino: 'campo-destino',
  monto: 'campo-monto',
  descripcion: 'campo-descripcion',
};
/** Nombre del campo en el contrato de la API -> campo del formulario. */
const CAMPO_API: Record<string, Campo> = {
  cuentaOrigen: 'origen',
  cuentaInscritaId: 'destino',
  monto: 'monto',
  descripcion: 'descripcion',
};

@Component({
  selector: 'app-nueva-transferencia',
  imports: [ReactiveFormsModule],
  templateUrl: './nueva-transferencia.html',
  styleUrl: './nueva-transferencia.css',
})
export class NuevaTransferencia {
  private readonly api = inject(TransferenciasApi);
  private readonly injector = inject(Injector);

  protected readonly cuentasOrigen = CUENTAS_ORIGEN;
  protected readonly descripcionMax = DESCRIPCION_MAX;
  protected readonly ids = IDS;

  protected readonly carga = signal<Carga>('cargando');
  protected readonly envio = signal<Envio>('inactivo');
  protected readonly cuentas = signal<CuentaInscrita[]>([]);
  protected readonly tope = signal<string | null>(null);
  protected readonly resultado = signal<RespuestaTransferencia | null>(null);
  /** Rechazo definitivo del servidor (tope, cuenta bloqueada…): la transferencia NO se creó. */
  protected readonly rechazo = signal<{ titulo: string; detalle: string } | null>(null);
  protected readonly intentoEnvio = signal(false);
  /** Contador para releer los errores del formulario cuando cambian fuera de un evento del usuario. */
  private readonly revision = signal(0);

  protected readonly form = new FormGroup({
    origen: new FormControl(CUENTAS_ORIGEN[0].clave, { nonNullable: true, validators: [Validators.required] }),
    destino: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    monto: new FormControl('', { nonNullable: true, validators: [montoValidator] }),
    descripcion: new FormControl('', { nonNullable: true, validators: [descripcionValidator] }),
  });

  private readonly montoTexto = toSignal(this.form.controls.monto.valueChanges, { initialValue: '' });

  /** Vista previa del monto interpretado: el cliente ve qué se enviará ANTES de confirmar. */
  protected readonly vistaPrevia = computed(() => {
    const texto = this.montoTexto();
    if (!texto.trim()) {
      return null;
    }
    const r = parseMontoCO(texto);
    return r.ok ? formatearCOP(r.valor) : null;
  });

  protected readonly cuentasActivas = computed(() => this.cuentas().filter((c) => c.estado === 'ACTIVA'));
  protected readonly topeTexto = computed(() => (this.tope() === null ? '' : formatearCOP(this.tope()!)));

  /** Lista de errores visibles, para el resumen y para cada campo. */
  protected readonly errores = computed(() => {
    this.revision();
    if (!this.intentoEnvio()) {
      return [] as { campo: Campo; mensaje: string }[];
    }
    return (Object.keys(IDS) as Campo[])
      .map((campo) => ({ campo, mensaje: this.mensajeDe(campo) }))
      .filter((e): e is { campo: Campo; mensaje: string } => e.mensaje !== null);
  });

  private readonly resumen = viewChild<ElementRef<HTMLElement>>('resumen');
  private readonly avisoRechazo = viewChild<ElementRef<HTMLElement>>('avisoRechazo');
  private readonly avisoIncierto = viewChild<ElementRef<HTMLElement>>('avisoIncierto');
  private readonly avisoExito = viewChild<ElementRef<HTMLElement>>('avisoExito');
  private readonly avisoCarga = viewChild<ElementRef<HTMLElement>>('avisoCarga');

  /**
   * Clave de idempotencia de la INTENCIÓN actual. Se crea una sola vez y se REUTILIZA en cada reintento de la
   * misma solicitud; solo se descarta tras un éxito o si el cliente cambia los datos. Es en memoria: nada en el navegador.
   */
  private intencion: { clave: string; huella: string } | null = null;
  private ultimaSolicitud: SolicitudTransferencia | null = null;

  constructor() {
    this.cargarCuentas();
  }

  // ───────────── carga de cuentas ─────────────

  protected cargarCuentas(): void {
    // Si la pantalla ya está lista (p. ej. tras un 409) la lista se refresca en segundo plano: no se oculta el
    // formulario ni el aviso de rechazo, y el foco no se pierde.
    const enSegundoPlano = this.carga() === 'listo';
    if (!enSegundoPlano) {
      this.carga.set('cargando');
    }
    this.api.cuentas().subscribe({
      next: (r) => {
        this.cuentas.set(r.cuentas);
        this.tope.set(r.topeDisponible);
        const elegida = this.form.controls.destino.value;
        if (elegida && !r.cuentas.some((c) => c.id === elegida && c.estado === 'ACTIVA')) {
          this.form.controls.destino.setValue('');
        }
        this.carga.set('listo');
      },
      error: () => {
        if (!enSegundoPlano) {
          this.carga.set('error');
          this.enfocar(this.avisoCarga);
        }
      },
    });
  }

  // ───────────── envío ─────────────

  protected enviar(): void {
    if (this.envio() === 'enviando' || this.envio() === 'incierto') {
      return; // evita el doble clic: una sola solicitud en vuelo
    }
    this.intentoEnvio.set(true);
    this.rechazo.set(null);
    this.form.markAllAsTouched();
    this.revision.update((n) => n + 1);

    if (this.form.invalid) {
      this.enfocar(this.resumen);
      return;
    }
    const solicitud = this.construirSolicitud();
    this.ultimaSolicitud = solicitud;
    this.ejecutar(solicitud);
  }

  /** Reintento tras un resultado incierto: MISMA solicitud y MISMA clave, así que el servidor no puede duplicar. */
  protected reintentar(): void {
    if (this.ultimaSolicitud && this.envio() === 'incierto') {
      this.ejecutar(this.ultimaSolicitud);
    }
  }

  /** El cliente decide cambiar los datos tras un resultado incierto: empieza una intención nueva. */
  protected cambiarDatos(): void {
    this.intencion = null;
    this.ultimaSolicitud = null;
    this.form.enable();
    this.envio.set('inactivo');
  }

  protected nuevaTransferencia(): void {
    this.intencion = null;
    this.ultimaSolicitud = null;
    this.resultado.set(null);
    this.intentoEnvio.set(false);
    this.form.reset({ origen: CUENTAS_ORIGEN[0].clave, destino: '', monto: '', descripcion: '' });
    this.envio.set('inactivo');
  }

  private construirSolicitud(): SolicitudTransferencia {
    const v = this.form.getRawValue();
    const monto = parseMontoCO(v.monto);
    if (!monto.ok) {
      throw new Error('inalcanzable: el formulario ya está validado');
    }
    const origen = CUENTAS_ORIGEN.find((c) => c.clave === v.origen)!;
    const solicitud: SolicitudTransferencia = {
      cuentaOrigen: origen.numero,
      cuentaInscritaId: v.destino,
      monto: monto.valor,
    };
    const descripcion = v.descripcion.trim();
    if (descripcion) {
      solicitud.descripcion = descripcion;
    }
    return solicitud;
  }

  private ejecutar(solicitud: SolicitudTransferencia): void {
    const huella = JSON.stringify(solicitud);
    if (!this.intencion || this.intencion.huella !== huella) {
      this.intencion = { clave: crypto.randomUUID(), huella };
    }
    this.envio.set('enviando');
    this.api.transferir(solicitud, this.intencion.clave).subscribe({
      next: (r) => {
        this.resultado.set(r);
        this.tope.set(r.topeDisponible);
        this.intencion = null; // intención cumplida: la próxima será otra clave
        this.envio.set('exito');
        this.enfocar(this.avisoExito);
      },
      error: (e: unknown) => this.alFallar(e),
    });
  }

  private alFallar(e: unknown): void {
    const http = e instanceof HttpErrorResponse ? e : null;
    const estado = http?.status ?? 0;

    // Sin respuesta (red, tiempo agotado) o error 5xx: NO sabemos si se creó. No se afirma que falló.
    if (e instanceof TimeoutError || estado === 0 || estado >= 500) {
      this.envio.set('incierto');
      this.form.disable();
      this.enfocar(this.avisoIncierto);
      return;
    }

    this.envio.set('inactivo');
    const cuerpo = (http?.error ?? {}) as Partial<ErrorApi>;
    switch (estado) {
      case 400:
        this.aplicarErroresServidor(cuerpo);
        return;
      case 404:
        this.rechazar('La cuenta destino ya no está disponible', 'Elige otra cuenta de la lista actualizada.');
        this.cargarCuentas();
        return;
      case 409:
        this.rechazar('La cuenta destino está bloqueada', 'No se puede transferir a una cuenta bloqueada. Elige otra.');
        this.cargarCuentas();
        return;
      case 422:
        if (cuerpo.codigo === 'TOPE_EXCEDIDO' && cuerpo.topeDisponible !== undefined) {
          this.tope.set(cuerpo.topeDisponible);
          this.rechazar(
            'El monto supera tu tope diario',
            `Hoy puedes transferir hasta $ ${formatearCOP(cuerpo.topeDisponible)}. Reduce el monto o inténtalo mañana.`,
          );
        } else {
          // Cualquier otra regla de negocio nueva (422): se muestra el mensaje del servidor, sin cambiar el front.
          this.intencion = null;
          this.rechazar('No pudimos procesar la solicitud', cuerpo.mensaje ?? 'Revisa los datos e inténtalo de nuevo.');
        }
        return;
      case 401:
        this.rechazar('Tu sesión expiró', 'Vuelve a iniciar sesión para continuar.');
        return;
      default:
        this.rechazar('No pudimos procesar la solicitud', 'Revisa los datos e inténtalo de nuevo.');
    }
  }

  private aplicarErroresServidor(cuerpo: Partial<ErrorApi>): void {
    for (const err of cuerpo.errores ?? []) {
      const campo = CAMPO_API[err.campo];
      if (campo) {
        this.form.controls[campo].setErrors({ servidor: err.motivo });
        this.form.controls[campo].markAsTouched();
      }
    }
    this.intentoEnvio.set(true);
    this.revision.update((n) => n + 1);
    this.enfocar(this.resumen);
  }

  private rechazar(titulo: string, detalle: string): void {
    this.rechazo.set({ titulo, detalle });
    this.enfocar(this.avisoRechazo);
  }

  // ───────────── ayudas de la plantilla ─────────────

  protected mensajeDe(campo: Campo): string | null {
    const errores = this.form.controls[campo].errors;
    if (!errores) {
      return null;
    }
    if (errores['servidor']) {
      return errores['servidor'] as string;
    }
    switch (campo) {
      case 'origen':
        return MENSAJES.origenRequerido;
      case 'destino':
        return MENSAJES.destinoRequerido;
      default:
        return (errores[campo] as string) ?? 'Valor inválido';
    }
  }

  protected errorVisible(campo: Campo): string | null {
    return this.intentoEnvio() || this.form.controls[campo].touched ? this.mensajeDe(campo) : null;
  }

  protected ultimos4(c: CuentaInscrita): string {
    return c.numeroEnmascarado.slice(-4);
  }

  protected tipoTexto(c: CuentaInscrita): string {
    return c.tipo === 'AHORROS' ? 'Ahorros' : 'Corriente';
  }

  protected montoEnviadoTexto(): string {
    const r = this.resultado();
    return r ? formatearCOP(r.monto) : '';
  }

  protected irACampo(campo: Campo, evento: Event): void {
    evento.preventDefault();
    document.getElementById(IDS[campo])?.focus();
  }

  protected montoSuperaTope(): boolean {
    const r = parseMontoCO(this.form.controls.monto.value);
    return r.ok && this.tope() !== null && r.centavos > aCentavos(this.tope()!);
  }

  private enfocar(ref: () => ElementRef<HTMLElement> | undefined): void {
    afterNextRender(() => ref()?.nativeElement.focus(), { injector: this.injector });
  }
}
