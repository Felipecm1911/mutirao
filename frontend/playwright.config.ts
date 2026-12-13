import { defineConfig, devices } from '@playwright/test'

/**
 * E2E contra o sistema de verdade (docker compose up: web em :5186, com dados demo).
 * Outra URL: E2E_BASE_URL=http://localhost:5185 npm run e2e (Vite + backend local).
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  retries: process.env.CI ? 1 : 0,
  // a bateria começa com várias contas novas ao mesmo tempo (bcrypt): 5 s de espera é pouco no início
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? 'github' : 'list',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:5186',
    locale: 'pt-BR',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'mobile', use: { ...devices['Pixel 7'] } },
  ],
})
