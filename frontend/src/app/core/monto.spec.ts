import { describe, expect, it } from 'vitest';
import { aCentavos, formatearCOP, parseMontoCO } from './monto';

function valor(texto: string): string {
  const r = parseMontoCO(texto);
  if (!r.ok) {
    throw new Error(`Se esperaba válido: "${texto}" -> ${r.motivo}`);
  }
  return r.valor;
}

describe('parseMontoCO', () => {
  it.each([
    ['1.250.000,50', '1250000.50'],
    ['1.250.000', '1250000.00'],
    ['1250000', '1250000.00'],
    ['1250000,5', '1250000.50'],
    ['1250000,05', '1250000.05'],
    ['1.000', '1000.00'],
    ['1000,00', '1000.00'],
    ['$ 1.250.000,50', '1250000.50'],
    ['$1.250.000,50', '1250000.50'],
    ['COP 5.000', '5000.00'],
    ['  5.000,00  ', '5000.00'],
    ['$\u00A01.250.000,50\u200B', '1250000.50'], // espacio no separable y carácter invisible, típicos al pegar de un chat
    ['9.999.999.999,99', '9999999999.99'],
  ])('interpreta "%s" como %s', (texto, esperado) => {
    expect(valor(texto)).toBe(esperado);
  });

  it('no pierde precisión con montos grandes (no usa number)', () => {
    // 9007199254740993 no cabe en un double; con 10 enteros no hay riesgo, pero el resultado debe ser exacto.
    const r = parseMontoCO('9.999.999.999,99');
    expect(r.ok && r.centavos).toBe(999999999999n);
  });

  it('quita ceros a la izquierda', () => {
    expect(valor('0001000')).toBe('1000.00');
  });

  describe('rechaza lo ambiguo o inválido', () => {
    it.each([
      ['1250.50', 'punto decimal estilo EE. UU.: 1000x de diferencia, se rechaza'],
      ['1.25', 'agrupación de miles incompleta'],
      ['1.2500', 'agrupación de miles incorrecta'],
      ['1,250,000.50', 'formato EE. UU.'],
      ['1.250.000,505', 'tres decimales'],
      ['1.250.000,', 'coma sin decimales'],
      [',50', 'sin parte entera'],
      ['1,2,3', 'varias comas'],
      ['abc', 'letras'],
      ['12a000', 'letras mezcladas'],
      ['1e6', 'notación científica'],
      ['10.000.000.000', '11 dígitos enteros'],
    ])('"%s" (%s)', (texto) => {
      expect(parseMontoCO(texto).ok).toBe(false);
    });

    it('vacío y solo espacios: obligatorio', () => {
      for (const t of ['', '   ', '$']) {
        const r = parseMontoCO(t);
        expect(r.ok).toBe(false);
        expect(!r.ok && r.motivo).toBe('El monto es obligatorio');
      }
    });

    it('negativo', () => {
      const r = parseMontoCO('-5.000');
      expect(!r.ok && r.motivo).toContain('negativo');
    });
  });

  describe('mínimo 1.000,00 (borde exacto)', () => {
    it('999,99 se rechaza', () => {
      const r = parseMontoCO('999,99');
      expect(!r.ok && r.motivo).toContain('mínimo');
    });
    it('1.000,00 se acepta', () => {
      expect(valor('1.000,00')).toBe('1000.00');
    });
    it('0 se rechaza', () => {
      expect(parseMontoCO('0').ok).toBe(false);
    });
  });

  it('el valor enviado cumple el patrón del contrato ^[0-9]{1,10}(\\.[0-9]{1,2})?$', () => {
    for (const t of ['1.250.000,50', '5000', '$ 9.999.999.999,99', '1000,5']) {
      expect(valor(t)).toMatch(/^[0-9]{1,10}(\.[0-9]{1,2})?$/);
    }
  });
});

describe('formatearCOP', () => {
  it.each([
    ['1250000.50', '1.250.000,50'],
    ['500000.00', '500.000,00'],
    ['0.00', '0,00'],
    ['1000.00', '1.000,00'],
    ['9999999999.99', '9.999.999.999,99'],
  ])('%s -> %s', (entrada, esperado) => {
    expect(formatearCOP(entrada)).toBe(esperado);
  });

  it('es la inversa de parseMontoCO', () => {
    expect(valor(formatearCOP('1250000.50'))).toBe('1250000.50');
  });
});

describe('aCentavos', () => {
  it('compara sin decimales flotantes', () => {
    expect(aCentavos('500000.00')).toBe(50000000n);
    expect(aCentavos('0.10') + aCentavos('0.20')).toBe(aCentavos('0.30')); // con double: 0.1 + 0.2 !== 0.3
  });
});
