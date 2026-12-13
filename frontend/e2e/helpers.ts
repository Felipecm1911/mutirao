import { expect, type Browser, type BrowserContextOptions, type Page } from '@playwright/test'

const uid = () => `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 7)}`

/** Chamada à API com o cookie da página e o CSRF (como o próprio app faz). */
export async function call<T = unknown>(page: Page, method: string, url: string, body?: unknown): Promise<T> {
  let xsrf = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value
  if (!xsrf) {
    await page.request.get('/api/auth/csrf')
    xsrf = (await page.context().cookies()).find((c) => c.name === 'XSRF-TOKEN')?.value
  }
  const res = await page.request.fetch(`/api${url}`, {
    method,
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(xsrf ?? '') },
    data: body,
  })
  if (!res.ok()) throw new Error(`${method} ${url} → ${res.status()} ${await res.text()}`)
  return res.status() === 204 ? (undefined as T) : ((await res.json()) as T)
}

export type Person = { page: Page; id: string; name: string; email: string }

/** Conta nova, já logada numa aba própria (contexto isolado). */
export async function person(browser: Browser, name = 'Pessoa E2E', options: BrowserContextOptions = {}): Promise<Person> {
  const page = await (await browser.newContext({ locale: 'pt-BR', ...options })).newPage()
  await page.goto('/entrar')
  const email = `e2e-${uid()}@teste.com`
  const me = await call<{ id: string }>(page, 'POST', '/auth/signup', { name, email, password: 'senha-forte-123' })
  return { page, id: me.id, name, email }
}

export type Board = { owner: Person; orgId: string; projectId: string; key: string; columns: { id: string; name: string }[] }

/** Organização + projeto novos do `owner`, com tarefas de título dado na primeira coluna. */
export async function board(owner: Person, titles: string[] = [], named?: { key: string; name: string }): Promise<Board> {
  const org = await call<{ id: string }>(owner.page, 'POST', '/orgs', { name: `Org ${uid()}` })
  const key =
    named?.key ??
    `E${uid()
      .slice(-5)
      .toUpperCase()
      .replace(/[^A-Z0-9]/g, 'X')}`
  const project = await call<{ id: string; columns: { id: string; name: string }[] }>(
    owner.page,
    'POST',
    `/orgs/${org.id}/projects`,
    {
      key,
      name: named?.name ?? 'Projeto E2E',
    },
  )
  for (const title of titles) {
    await call(owner.page, 'POST', `/projects/${project.id}/tasks`, { title, priority: 'MEDIUM' })
  }
  // a organização nova vira a escolhida neste navegador
  await owner.page.evaluate((id) => localStorage.setItem('mutirao-org', id), org.id)
  return { owner, orgId: org.id, projectId: project.id, key, columns: project.columns }
}

const MAILPIT = process.env.E2E_MAILPIT_URL ?? 'http://localhost:8026'

/** Link do convite tirado do e-mail que chegou no Mailpit (o e-mail de verdade do compose local). */
export async function inviteLinkFor(page: Page, email: string): Promise<string> {
  for (let i = 0; i < 40; i++) {
    const search = await page.request.get(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:"${email}"`)}`)
    const { messages } = (await search.json()) as { messages: { ID: string }[] }
    if (messages?.length) {
      const msg = (await (await page.request.get(`${MAILPIT}/api/v1/message/${messages[0].ID}`)).json()) as { Text: string }
      const m = msg.Text.match(/\/convite\?token=[A-Za-z0-9_-]+/)
      if (m) return m[0]
    }
    await page.waitForTimeout(250)
  }
  throw new Error(`Convite para ${email} não chegou no Mailpit`)
}

/** Convida `who` para a organização (e-mail de verdade), aceita o convite e põe no projeto com o papel pedido. */
export async function addMember(b: Board, who: Person, role: 'MANAGER' | 'MEMBER' | 'VIEWER') {
  await call(b.owner.page, 'POST', `/orgs/${b.orgId}/invites`, { email: who.email, role: 'MEMBER' })
  const link = await inviteLinkFor(who.page, who.email)
  await call(who.page, 'POST', '/invites/accept', { token: link.split('token=')[1] })
  await call(b.owner.page, 'PUT', `/projects/${b.projectId}/members/${who.id}`, { role })
  await who.page.evaluate((id) => localStorage.setItem('mutirao-org', id), b.orgId)
}

export async function openBoard(p: Person, b: Board) {
  await p.page.goto(`/p/${b.projectId}`)
  await expect(p.page.getByRole('region', { name: 'A fazer', exact: true })).toBeVisible()
}

/** Cartões de uma coluna, na ordem da tela. */
export function lane(page: Page, column: string) {
  return page.getByRole('region', { name: column, exact: true }).locator('[data-task]')
}

export async function laneRefs(page: Page, column: string): Promise<string[]> {
  return lane(page, column).evaluateAll((els) => els.map((e) => (e as HTMLElement).dataset.task ?? ''))
}

export async function loginAs(page: Page, email: string, password = 'demo1234') {
  await page.goto('/entrar')
  await page.getByLabel('E-mail').fill(email)
  await page.getByLabel('Senha').fill(password)
  // testes em paralelo entram na mesma conta demo; a trava por conta devolve 429 a quem chega junto
  for (let i = 0; i < 8; i++) {
    const res = page.waitForResponse((r) => r.url().endsWith('/api/auth/login'))
    await page.getByRole('button', { name: 'Entrar', exact: true }).click()
    if ((await res).status() !== 429) break
    await page.waitForTimeout(300 + Math.random() * 500)
  }
  await expect(page).not.toHaveURL(/entrar/)
}
