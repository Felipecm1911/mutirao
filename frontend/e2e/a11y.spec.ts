import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { loginAs } from './helpers'

async function noSeriousViolations(page: Page) {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()
  const serious = results.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')
  expect(serious.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`)).toEqual([])
}

for (const theme of ['light', 'dark'] as const) {
  test.describe(`acessibilidade (${theme})`, () => {
    test.use({ colorScheme: theme })

    test('login', async ({ page }) => {
      await page.goto('/entrar')
      await noSeriousViolations(page)
    })

    test('painel, quadro, detalhe, lista, relatórios e equipe', async ({ page }) => {
      await loginAs(page, 'ana@mutirao.test')
      await expect(page.getByRole('heading', { name: 'Suas tarefas' })).toBeVisible()
      await noSeriousViolations(page)

      await page.goto('/projetos')
      await page
        .getByRole('main')
        .getByRole('link', { name: /Novo site institucional/ })
        .click()
      await expect(page.getByRole('region', { name: 'Em andamento' })).toBeVisible()
      await noSeriousViolations(page)

      await page.getByRole('button', { name: /^Abrir SITE-10/ }).click()
      await expect(page.getByRole('dialog').getByText('Reproduzi.', { exact: false })).toBeVisible()
      await noSeriousViolations(page)
      await page.getByRole('dialog').getByRole('button', { name: 'Fechar' }).first().click()

      await page.getByRole('link', { name: 'Lista' }).click()
      await expect(page.getByRole('table')).toBeVisible()
      await noSeriousViolations(page)

      await page.getByRole('link', { name: 'Relatórios' }).click()
      await expect(page.getByText('Distribuição por responsável')).toBeVisible()
      await noSeriousViolations(page)

      await page.goto('/equipe')
      await expect(page.getByRole('heading', { name: 'Estúdio Aurora' })).toBeVisible()
      await noSeriousViolations(page)
    })
  })
}
