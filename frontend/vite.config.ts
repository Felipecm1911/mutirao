/// <reference types="vitest/config" />
import path from 'node:path'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': path.resolve(import.meta.dirname, 'src') } },
  server: {
    port: 5185,
    strictPort: true, // 5173, 5180 e 5182 são de outros projetos
    // mesma origem para o cookie de sessão e o CSRF: o navegador só fala com o Vite
    proxy: { '/api': 'http://localhost:8084', '/ws': { target: 'ws://localhost:8084', ws: true } },
  },
  test: {
    environment: 'node',
    globals: true,
    include: ['src/**/*.test.{ts,tsx}'],
    coverage: { include: ['src/**/*.{ts,tsx}'], exclude: ['src/**/*.test.*'], reporter: ['text-summary', 'lcov'] },
  },
})
