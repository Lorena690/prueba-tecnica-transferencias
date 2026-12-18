import { defineConfig } from '@playwright/test';

/**
 * Revisión automática de accesibilidad (axe-core) sobre la pantalla real, en Chrome instalado en el equipo.
 * La API se simula con page.route: la prueba es determinista y no necesita el backend.
 */
export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.e2e.ts',
  reporter: [['list']],
  use: { baseURL: 'http://localhost:4200', channel: 'chrome' },
  webServer: {
    command: 'npx ng serve --port 4200',
    url: 'http://localhost:4200',
    reuseExistingServer: true,
    timeout: 120_000,
  },
});
