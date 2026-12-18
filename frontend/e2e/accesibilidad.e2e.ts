import AxeBuilder from '@axe-core/playwright';
import { Page, expect, test } from '@playwright/test';

const CUENTAS = {
  topeDisponible: '500000.00',
  cuentas: [
    { id: 'CI-01', alias: 'Arriendo', banco: 'Banco Cordillera', tipo: 'AHORROS', numeroEnmascarado: 'XXXXXX4821', estado: 'ACTIVA' },
    { id: 'CI-02', alias: 'Mamá', banco: 'Banco del Valle', tipo: 'AHORROS', numeroEnmascarado: 'XXXXXX7712', estado: 'ACTIVA' },
    { id: 'CI-03', alias: 'Taller', banco: 'Banco del Valle', tipo: 'CORRIENTE', numeroEnmascarado: 'XXXXXX3355', estado: 'BLOQUEADA' },
  ],
};
const ETIQUETAS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'];

async function simular(page: Page, opciones: { cuentas?: unknown; cuentasStatus?: number; transferir?: { status: number; body?: unknown } } = {}) {
  await page.route('**/v1/cuentas-inscritas', (r) =>
    r.fulfill({ status: opciones.cuentasStatus ?? 200, contentType: 'application/json', body: JSON.stringify(opciones.cuentas ?? CUENTAS) }),
  );
  if (opciones.transferir) {
    const t = opciones.transferir;
    await page.route('**/v1/transferencias', (r) =>
      t.status === 0 ? r.abort('failed') : r.fulfill({ status: t.status, contentType: 'application/json', body: JSON.stringify(t.body ?? {}) }),
    );
  }
}

async function auditar(page: Page, contexto: string) {
  const resultado = await new AxeBuilder({ page }).withTags(ETIQUETAS).analyze();
  const resumen = resultado.violations.map((v) => `${v.id} (${v.impact}): ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`);
  expect(resumen, `Violaciones de accesibilidad en "${contexto}"`).toEqual([]);
}

async function llenar(page: Page, monto = '250.000,50') {
  await page.getByRole('radio', { name: /Arriendo/ }).check();
  await page.getByLabel('Monto (COP)').fill(monto);
}

test.describe('Accesibilidad WCAG 2.2 AA – pantalla Nueva transferencia', () => {
  test('lista de cuentas y formulario', async ({ page }) => {
    await simular(page);
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Nueva transferencia' })).toBeVisible();
    await auditar(page, 'formulario');
  });

  test('formulario con monto interpretado y descripción', async ({ page }) => {
    await simular(page);
    await page.goto('/');
    await llenar(page, '$ 1.250.000,50');
    await page.getByLabel('Descripción (opcional)').fill('Arriendo marzo');
    await expect(page.getByText('Se enviarán')).toContainText('1.250.000,50');
    await auditar(page, 'formulario lleno');
  });

  test('cargando', async ({ page }) => {
    await page.route('**/v1/cuentas-inscritas', () => new Promise(() => {})); // nunca responde
    await page.goto('/');
    await expect(page.getByRole('status').first()).toContainText('Cargando');
    await auditar(page, 'cargando');
  });

  test('lista vacía', async ({ page }) => {
    await simular(page, { cuentas: { cuentas: [], topeDisponible: '3000000.00' } });
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'Aún no tienes cuentas inscritas' })).toBeVisible();
    await auditar(page, 'lista vacía');
  });

  test('error de red al cargar', async ({ page }) => {
    await page.route('**/v1/cuentas-inscritas', (r) => r.abort('failed'));
    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'No pudimos cargar tus cuentas' })).toBeVisible();
    await expect(page.getByRole('region', { name: 'No pudimos cargar tus cuentas' })).toBeFocused();
    await auditar(page, 'error de red');
  });

  test('errores de validación: resumen enfocado y enlaces a los campos', async ({ page }) => {
    await simular(page);
    await page.goto('/');
    await page.getByRole('button', { name: 'Transferir' }).click();
    const resumen = page.getByRole('region', { name: /Revisa estos datos/ });
    await expect(resumen).toBeFocused();
    await auditar(page, 'errores de validación');
    await resumen.getByRole('link', { name: 'Selecciona la cuenta destino' }).click();
    await expect(page.locator('#campo-destino')).toBeFocused();
  });

  test('rechazo por tope diario', async ({ page }) => {
    await simular(page, {
      transferir: { status: 422, body: { codigo: 'TOPE_EXCEDIDO', mensaje: 'x', topeDisponible: '500000.00' } },
    });
    await page.goto('/');
    await llenar(page, '600.000');
    await page.getByRole('button', { name: 'Transferir' }).click();
    await expect(page.getByRole('heading', { name: 'El monto supera tu tope diario' })).toBeVisible();
    await auditar(page, 'rechazo por tope');
  });

  test('resultado incierto por caída de red', async ({ page }) => {
    await simular(page, { transferir: { status: 0 } });
    await page.goto('/');
    await llenar(page);
    await page.getByRole('button', { name: 'Transferir' }).click();
    await expect(page.getByRole('heading', { name: 'No pudimos confirmar tu transferencia' })).toBeVisible();
    await auditar(page, 'resultado incierto');
  });

  test('transferencia en proceso', async ({ page }) => {
    await simular(page, {
      transferir: {
        status: 201,
        body: { id: 'T-10051', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '249999.50', creadaEn: '2026-03-10T15:00:00Z' },
      },
    });
    await page.goto('/');
    await llenar(page);
    await page.getByRole('button', { name: 'Transferir' }).click();
    await expect(page.getByRole('region', { name: 'Transferencia en proceso' })).toBeFocused();
    await auditar(page, 'transferencia en proceso');
  });
});

test.describe('Reflow y uso con teclado', () => {
  test('a 320 px de ancho no hay desplazamiento horizontal (WCAG 1.4.10) en ningún estado', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 640 });
    await simular(page, { transferir: { status: 422, body: { codigo: 'TOPE_EXCEDIDO', topeDisponible: '500000.00' } } });
    await page.goto('/');
    const sinScroll = () => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
    expect(await sinScroll()).toBe(true);
    await llenar(page, '1.250.000.000,50');
    await page.getByRole('button', { name: 'Transferir' }).click();
    expect(await sinScroll()).toBe(true);
    await auditar(page, '320 px');
  });

  test('a 320 px con zoom de texto 200 % tampoco se rompe', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 640 });
    await simular(page);
    await page.goto('/');
    await page.addStyleTag({ content: 'html { font-size: 200% }' });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
  });

  test('las áreas táctiles miden al menos 24×24 px (WCAG 2.5.8)', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 640 });
    await simular(page);
    await page.goto('/');
    for (const objetivo of [page.getByRole('radio', { name: /Arriendo/ }), page.getByLabel('Monto (COP)'), page.getByRole('button', { name: 'Transferir' })]) {
      const caja = (await objetivo.boundingBox())!;
      expect(caja.width).toBeGreaterThanOrEqual(24);
      expect(caja.height).toBeGreaterThanOrEqual(24);
    }
  });

  test('se puede transferir solo con el teclado', async ({ page }) => {
    await simular(page, {
      transferir: {
        status: 201,
        body: { id: 'T-10051', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '249999.50', creadaEn: 'x' },
      },
    });
    await page.goto('/');
    await page.keyboard.press('Tab'); // enlace "Saltar al contenido"
    await expect(page.getByRole('link', { name: 'Saltar al contenido' })).toBeFocused();
    await page.getByLabel('Cuenta de origen').focus();
    await page.keyboard.press('Tab'); // primer radio
    await page.keyboard.press('Space');
    await page.keyboard.press('ArrowDown'); // las flechas cambian de cuenta dentro del grupo de radios
    await expect(page.getByRole('radio', { name: /Mamá/ })).toBeChecked();
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('Tab'); // el grupo de radios es UNA sola parada: sigue el monto
    await expect(page.getByLabel('Monto (COP)')).toBeFocused();
    await page.keyboard.type('250.000,50');
    await page.keyboard.press('Enter'); // envía el formulario
    await expect(page.getByRole('heading', { name: 'Transferencia en proceso' })).toBeVisible();
  });

  test('el foco es visible (WCAG 2.4.7 / 2.4.11)', async ({ page }) => {
    await simular(page);
    await page.goto('/');
    await page.getByLabel('Monto (COP)').focus();
    await page.keyboard.press('Shift+Tab');
    await page.keyboard.press('Tab');
    const contorno = await page.getByLabel('Monto (COP)').evaluate((e) => getComputedStyle(e).outlineWidth);
    expect(parseFloat(contorno)).toBeGreaterThanOrEqual(2);
  });

  test('no guarda nada del formulario en localStorage ni sessionStorage', async ({ page }) => {
    await simular(page, {
      transferir: { status: 201, body: { id: 'T-1', estado: 'PENDIENTE', monto: '250000.50', topeDisponible: '0.00', creadaEn: 'x' } },
    });
    await page.goto('/');
    await llenar(page);
    await page.getByRole('button', { name: 'Transferir' }).click();
    await expect(page.getByRole('heading', { name: 'Transferencia en proceso' })).toBeVisible();
    const almacen = await page.evaluate(() => ({ l: localStorage.length, s: sessionStorage.length, c: document.cookie }));
    expect(almacen).toEqual({ l: 0, s: 0, c: '' });
  });
});
