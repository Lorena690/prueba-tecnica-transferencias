import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clienteInterceptor } from '../core/cliente.interceptor';
import { RespuestaCuentas } from '../core/modelos';
import { TIEMPO_ESPERA_MS } from '../core/transferencias-api';
import { NuevaTransferencia } from './nueva-transferencia';

const CUENTAS: RespuestaCuentas = {
  topeDisponible: '500000.00',
  cuentas: [
    { id: 'CI-01', alias: 'Arriendo', banco: 'Banco Cordillera', tipo: 'AHORROS', numeroEnmascarado: 'XXXXXX4821', estado: 'ACTIVA' },
    { id: 'CI-02', alias: 'Mamá', banco: 'Banco del Valle', tipo: 'AHORROS', numeroEnmascarado: 'XXXXXX7712', estado: 'ACTIVA' },
    { id: 'CI-03', alias: 'Taller', banco: 'Banco del Valle', tipo: 'CORRIENTE', numeroEnmascarado: 'XXXXXX3355', estado: 'BLOQUEADA' },
  ],
};

describe('NuevaTransferencia', () => {
  let fixture: ComponentFixture<NuevaTransferencia>;
  let http: HttpTestingController;
  let el: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [NuevaTransferencia],
      providers: [provideHttpClient(withInterceptors([clienteInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(NuevaTransferencia);
    el = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  // ───── ayudas ─────
  const q = <T extends Element>(sel: string) => el.querySelector<T>(sel);
  async function estable() {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }
  async function cargar(respuesta: RespuestaCuentas = CUENTAS) {
    http.expectOne('/v1/cuentas-inscritas').flush(respuesta);
    await estable();
  }
  async function escribir(selector: string, texto: string) {
    const input = q<HTMLInputElement>(selector)!;
    input.value = texto;
    input.dispatchEvent(new Event('input'));
    await estable();
  }
  async function elegirDestino(id: string) {
    const radio = q<HTMLInputElement>(`#cuenta-${id}`)!;
    radio.click();
    await estable();
  }
  async function enviar() {
    q<HTMLButtonElement>('button[type="submit"]')!.click();
    await estable();
  }
  async function llenarFormularioValido(monto = '250.000,50') {
    await elegirDestino('CI-01');
    await escribir('#campo-monto', monto);
  }
  function pedirPost() {
    return http.expectOne('/v1/transferencias');
  }

  // ───── estados de carga ─────
  describe('carga de cuentas', () => {
    it('muestra "cargando" mientras espera', () => {
      expect(q('[role="status"]')?.textContent).toContain('Cargando tus cuentas');
      expect(q('form')).toBeNull();
      http.expectOne('/v1/cuentas-inscritas').flush(CUENTAS);
    });

    it('envía el cliente simulado en X-Cliente-Id', () => {
      const req = http.expectOne('/v1/cuentas-inscritas');
      expect(req.request.headers.get('X-Cliente-Id')).toBe('C-1001');
      req.flush(CUENTAS);
    });

    it('lista las cuentas con solo los últimos 4 dígitos y el tope', async () => {
      await cargar();
      expect(el.textContent).toContain('terminada en 4821');
      expect(el.textContent).toContain('$ 500.000,00');
      expect(el.textContent).not.toContain('XXXXXX');
      expect(q('#cuenta-CI-03')!.hasAttribute('disabled')).toBe(true);
      expect(el.textContent).toContain('Bloqueada, no disponible');
    });

    it('lista vacía: explica qué hacer y no muestra el formulario', async () => {
      await cargar({ cuentas: [], topeDisponible: '3000000.00' });
      expect(el.textContent).toContain('Aún no tienes cuentas inscritas');
      expect(q('form')).toBeNull();
    });

    it('error de red: aviso con "Reintentar" que vuelve a pedir la lista', async () => {
      http.expectOne('/v1/cuentas-inscritas').error(new ProgressEvent('error'));
      await estable();
      expect(el.textContent).toContain('No pudimos cargar tus cuentas');
      expect(el.textContent).toContain('No se ha enviado ninguna transferencia');
      q<HTMLButtonElement>('section button')!.click();
      await estable();
      await cargar();
      expect(q('form')).not.toBeNull();
    });
  });

  // ───── validación en cliente ─────
  describe('validación', () => {
    beforeEach(async () => cargar());

    it('al enviar vacío: resumen de errores, sin llamar a la API', async () => {
      await enviar();
      http.expectNone('/v1/transferencias');
      expect(q('#h-resumen')!.textContent).toContain('(2)');
      expect(el.textContent).toContain('Selecciona la cuenta destino');
      expect(q('#campo-monto')!.getAttribute('aria-invalid')).toBe('true');
    });

    it.each([
      ['999,99', 'mínimo'],
      ['1250.50', 'punto de miles y coma decimal'],
      ['abc', 'punto de miles y coma decimal'],
    ])('monto "%s" muestra error y no envía', async (monto, texto) => {
      await llenarFormularioValido(monto);
      await enviar();
      http.expectNone('/v1/transferencias');
      expect(q('#err-monto')!.textContent).toContain(texto);
    });

    it('descripción: más de 30 caracteres o símbolos', async () => {
      await llenarFormularioValido();
      await escribir('#campo-descripcion', 'a'.repeat(31));
      await enviar();
      expect(q('#err-descripcion')!.textContent).toContain('máximo 30');
      await escribir('#campo-descripcion', 'Hola!');
      await enviar();
      expect(q('#err-descripcion')!.textContent).toContain('letras, números y espacios');
      http.expectNone('/v1/transferencias');
    });

    it('vista previa del monto interpretado', async () => {
      await escribir('#campo-monto', '$ 1.250.000,5');
      expect(q('#vista-monto')!.textContent).toContain('$ 1.250.000,50');
    });

    it('avisa si el monto supera el tope disponible', async () => {
      await escribir('#campo-monto', '600.000');
      expect(q('#vista-monto')!.textContent).toContain('supera tu tope');
    });
  });

  // ───── envío ─────
  describe('envío', () => {
    beforeEach(async () => cargar());

    it('convierte el monto del formato colombiano al contrato y usa una Idempotency-Key UUID', async () => {
      await llenarFormularioValido('250.000,50');
      await escribir('#campo-descripcion', '  Arriendo marzo ');
      await enviar();
      const req = pedirPost();
      expect(req.request.body).toEqual({
        cuentaOrigen: 'AH-55120034',
        cuentaInscritaId: 'CI-01',
        monto: '250000.50',
        descripcion: 'Arriendo marzo',
      });
      expect(req.request.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
      expect(req.request.headers.get('X-Cliente-Id')).toBe('C-1001');
      req.flush({ id: 'T-10051', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '249999.50', creadaEn: '2026-03-10T15:00:00Z' });
    });

    it('el número completo de la cuenta de origen no está en el DOM', async () => {
      expect(el.innerHTML).not.toContain('55120034');
      expect(el.textContent).toContain('terminada en 0034');
    });

    it('éxito: "Transferencia en proceso", con número, y actualiza el tope', async () => {
      await llenarFormularioValido();
      await enviar();
      pedirPost().flush({ id: 'T-10051', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '249999.50', creadaEn: '2026-03-10T15:00:00Z' });
      await estable();
      expect(q('#h-exito')!.textContent).toContain('Transferencia en proceso');
      expect(el.textContent).toContain('T-10051');
      expect(el.textContent).toContain('$ 250.000,50');
      expect(el.textContent).toContain('$ 249.999,50');
      expect(q('form')).toBeNull();
    });

    it('doble clic: una sola solicitud en vuelo', async () => {
      await llenarFormularioValido();
      const boton = q<HTMLButtonElement>('button[type="submit"]')!;
      boton.click();
      boton.click();
      boton.click();
      await estable();
      const req = pedirPost(); // expectOne falla si hubiera más de una
      expect(boton.getAttribute('aria-disabled')).toBe('true');
      expect(boton.textContent).toContain('Enviando');
      req.flush({ id: 'T-1', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '0.00', creadaEn: 'x' });
    });

    it('otra transferencia después de un éxito usa una clave NUEVA', async () => {
      await llenarFormularioValido();
      await enviar();
      const r1 = pedirPost();
      const clave1 = r1.request.headers.get('Idempotency-Key');
      r1.flush({ id: 'T-1', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '0.00', creadaEn: 'x' });
      await estable();
      q<HTMLButtonElement>('#h-exito ~ button')!.click();
      await estable();
      await llenarFormularioValido();
      await enviar();
      const r2 = pedirPost();
      expect(r2.request.headers.get('Idempotency-Key')).not.toBe(clave1);
      r2.flush({ id: 'T-2', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '0.00', creadaEn: 'x' });
    });
  });

  // ───── el caso del incidente: tiempo agotado ─────
  describe('resultado incierto (tiempo agotado / red caída / 5xx)', () => {
    beforeEach(async () => cargar());

    it('no afirma que falló, bloquea los campos y reintenta con la MISMA clave', async () => {
      await llenarFormularioValido();
      await enviar();
      const intento1 = pedirPost();
      const clave = intento1.request.headers.get('Idempotency-Key');
      intento1.error(new ProgressEvent('error'));
      await estable();

      expect(q('#h-incierto')!.textContent).toContain('No pudimos confirmar');
      expect(el.textContent).toContain('no se cobrará dos veces');
      expect(el.textContent).not.toContain('No pudimos completar la transferencia'); // el mensaje que indujo duplicados
      expect(q<HTMLInputElement>('#campo-monto')!.disabled).toBe(true);

      q<HTMLButtonElement>('#h-incierto ~ .acciones .boton')!.click();
      await estable();
      const intento2 = pedirPost();
      expect(intento2.request.headers.get('Idempotency-Key')).toBe(clave);
      expect(intento2.request.body).toEqual(intento1.request.body);
      intento2.flush(
        { id: 'T-10051', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '249999.50', creadaEn: 'x' },
      );
      await estable();
      expect(q('#h-exito')).not.toBeNull();
    });

    it('un 500 también es incierto (el servidor pudo haber guardado antes de fallar)', async () => {
      await llenarFormularioValido();
      await enviar();
      pedirPost().flush({}, { status: 503, statusText: 'Service Unavailable' });
      await estable();
      expect(q('#h-incierto')).not.toBeNull();
    });

    it('tiempo agotado en el cliente: queda incierto', async () => {
      vi.useFakeTimers();
      await llenarFormularioValido();
      await enviar();
      pedirPost(); // sin respuesta
      vi.advanceTimersByTime(TIEMPO_ESPERA_MS + 1);
      await estable();
      expect(q('#h-incierto')).not.toBeNull();
    });

    it('"Cambiar los datos" habilita el formulario y empieza una intención nueva (clave nueva)', async () => {
      await llenarFormularioValido();
      await enviar();
      const r1 = pedirPost();
      const clave1 = r1.request.headers.get('Idempotency-Key');
      r1.error(new ProgressEvent('error'));
      await estable();
      q<HTMLButtonElement>('.acciones .boton-secundario')!.click();
      await estable();
      expect(q<HTMLInputElement>('#campo-monto')!.disabled).toBe(false);
      await escribir('#campo-monto', '300.000');
      await enviar();
      const r2 = pedirPost();
      expect(r2.request.headers.get('Idempotency-Key')).not.toBe(clave1);
      r2.flush({ id: 'T-2', estado: 'PENDIENTE', monto: '300000.00', topeDisponible: '200000.00', creadaEn: 'x' });
    });
  });

  // ───── rechazos del servidor ─────
  describe('rechazos', () => {
    beforeEach(async () => cargar());

    it('422 por tope: explica cuánto puede transferir, actualiza el tope y conserva los datos', async () => {
      await llenarFormularioValido('600.000');
      await enviar();
      pedirPost().flush(
        { codigo: 'TOPE_EXCEDIDO', mensaje: 'x', topeDisponible: '500000.00' },
        { status: 422, statusText: 'Unprocessable' },
      );
      await estable();
      expect(q('#h-rechazo')!.textContent).toContain('supera tu tope diario');
      expect(q('#h-rechazo')!.parentElement!.textContent).toContain('$ 500.000,00');
      expect(q<HTMLInputElement>('#campo-monto')!.value).toBe('600.000');
      expect(q('form')).not.toBeNull();
    });

    it('422 de una regla nueva: muestra el mensaje que envía el servidor', async () => {
      await llenarFormularioValido('600.000');
      await enviar();
      pedirPost().flush(
        { codigo: 'CUENTA_NUEVA_LIMITE', mensaje: 'Una cuenta inscrita hace menos de 24 horas admite hasta $ 500.000,00 por transferencia.' },
        { status: 422, statusText: 'Unprocessable' },
      );
      await estable();
      expect(q('#h-rechazo')!.parentElement!.textContent).toContain('menos de 24 horas');
    });

    it('400 del servidor: muestra el motivo en el campo correspondiente', async () => {
      await llenarFormularioValido();
      await enviar();
      pedirPost().flush(
        { codigo: 'DATOS_INVALIDOS', errores: [{ campo: 'monto', motivo: 'El monto mínimo por transferencia es 1000.00' }] },
        { status: 400, statusText: 'Bad Request' },
      );
      await estable();
      expect(q('#err-monto')!.textContent).toContain('mínimo');
    });

    it('409 cuenta bloqueada: avisa y recarga la lista', async () => {
      await llenarFormularioValido();
      await enviar();
      pedirPost().flush({ codigo: 'CUENTA_BLOQUEADA' }, { status: 409, statusText: 'Conflict' });
      await estable();
      expect(q('#h-rechazo')!.textContent).toContain('bloqueada');
      http.expectOne('/v1/cuentas-inscritas').flush(CUENTAS);
    });
  });

  // ───── almacenamiento del navegador ─────
  it('no guarda nada en localStorage ni sessionStorage', async () => {
    await cargar();
    await llenarFormularioValido();
    await enviar();
    pedirPost().flush({ id: 'T-1', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '0.00', creadaEn: 'x' });
    await estable();
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
  });
});
