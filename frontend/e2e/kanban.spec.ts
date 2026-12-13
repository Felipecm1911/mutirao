import { expect, test } from '@playwright/test'
import { addMember, board, call, lane, laneRefs, openBoard, person } from './helpers'

test('cria tarefa pela tela e ela aparece no quadro e no detalhe', async ({ browser }) => {
  const ana = await person(browser, 'Ana Teste')
  const b = await board(ana)
  await openBoard(ana, b)
  const page = ana.page

  await page.getByRole('button', { name: 'Nova tarefa' }).click()
  const dialog = page.getByRole('dialog', { name: 'Nova tarefa' })
  await dialog.getByRole('button', { name: 'Criar tarefa' }).click()
  await expect(dialog.getByText('Informe o título')).toBeVisible()

  await dialog.getByLabel('Título').fill('Escrever o manual')
  await dialog.getByLabel('Prioridade').selectOption({ label: 'Alta' })
  await dialog.getByLabel('Prazo').fill('2031-01-15')
  await dialog.locator('label', { hasText: 'Ana Teste' }).click()
  await dialog.getByRole('button', { name: 'Criar tarefa' }).click()

  // a tarefa nova abre no painel lateral, com número sequencial
  const sheet = page.getByRole('dialog', { name: `${b.key}-1: Escrever o manual` })
  await expect(sheet).toBeVisible()
  await expect(sheet.getByLabel('Título')).toHaveValue('Escrever o manual')
  await sheet.getByRole('button', { name: 'Fechar' }).click()
  await expect(lane(page, 'A fazer')).toHaveCount(1)
  await expect(lane(page, 'A fazer').first()).toContainText('Escrever o manual')
})

test('arrastar com o mouse muda a coluna e a ordem, e isso fica salvo', async ({ browser, isMobile }) => {
  test.skip(isMobile, 'no celular o cartão se move pelo detalhe (teste abaixo)')
  const ana = await person(browser)
  const b = await board(ana, ['Primeira', 'Segunda', 'Terceira'])
  await openBoard(ana, b)
  const page = ana.page
  const first = `${b.key}-1`
  const third = `${b.key}-3`

  // Terceira → Em andamento (coluna vazia)
  await page
    .locator(`[data-task="${third}"]`)
    .dragTo(page.getByRole('region', { name: 'Em andamento' }).locator('ul'), { steps: 12 })
  await expect.poll(() => laneRefs(page, 'Em andamento')).toEqual([third])

  // Primeira → acima da Terceira
  await page.locator(`[data-task="${first}"]`).dragTo(page.locator(`[data-task="${third}"]`), {
    steps: 12,
    targetPosition: { x: 40, y: 8 },
  })
  await expect.poll(() => laneRefs(page, 'Em andamento')).toEqual([first, third])

  // recarregar: o servidor guardou posição e coluna
  await page.reload()
  await expect.poll(() => laneRefs(page, 'Em andamento')).toEqual([first, third])
  await expect.poll(() => laneRefs(page, 'A fazer')).toEqual([`${b.key}-2`])

  // e o histórico registrou a mudança de coluna
  await page.getByRole('button', { name: `Abrir ${third}: Terceira` }).click()
  await expect(page.getByRole('dialog').getByText('moveu de A fazer para Em andamento')).toBeVisible()
})

test('mover só com o teclado', async ({ browser, isMobile }) => {
  test.skip(isMobile, 'teclado físico')
  const ana = await person(browser)
  const b = await board(ana, ['Tecla'])
  await openBoard(ana, b)
  const page = ana.page
  await page.getByRole('button', { name: `Mover ${b.key}-1` }).focus()
  // cada passo espera o anúncio para leitor de tela (o mesmo que a pessoa ouviria)
  await page.keyboard.press('Space')
  await expect(page.getByText(`${b.key}-1 sobre a coluna A fazer.`)).toBeAttached()
  await page.keyboard.press('ArrowRight')
  await expect(page.getByText(`${b.key}-1 sobre a coluna Em andamento.`)).toBeAttached()
  await page.keyboard.press('Space')
  await expect(page.getByText(`${b.key}-1 solto em Em andamento.`)).toBeAttached()
  await expect.poll(() => laneRefs(page, 'Em andamento')).toEqual([`${b.key}-1`])
  await page.reload()
  await expect.poll(() => laneRefs(page, 'Em andamento')).toEqual([`${b.key}-1`])
})

test('mover pelo seletor de coluna no detalhe da tarefa e concluir', async ({ browser }) => {
  const ana = await person(browser)
  const b = await board(ana, ['Pelo seletor'])
  await openBoard(ana, b)
  const page = ana.page
  await page.getByRole('button', { name: `Abrir ${b.key}-1: Pelo seletor` }).click()
  const sheet = page.getByRole('dialog')
  await sheet.getByLabel('Coluna').selectOption({ label: 'Concluído' })
  await expect(sheet.getByText(/concluída agora/)).toBeVisible()
  await sheet.getByRole('button', { name: 'Fechar' }).click()
  await expect.poll(() => laneRefs(page, 'Concluído')).toEqual([`${b.key}-1`])
})

test('duas pessoas: o que uma move aparece na tela da outra sem recarregar', async ({ browser }) => {
  const ana = await person(browser, 'Ana')
  const bia = await person(browser, 'Bia')
  const b = await board(ana, ['Ao vivo'])
  await addMember(b, bia, 'MEMBER')
  await openBoard(ana, b)
  await openBoard(bia, b)
  await expect(bia.page.getByText('Ao vivo', { exact: true }).filter({ visible: true }).first()).toBeVisible()

  const ref = `${b.key}-1`
  const task = (await call<{ id: string; version: number }[]>(ana.page, 'GET', `/projects/${b.projectId}/tasks`))[0]
  // Ana move pela API (como outro navegador faria); a tela da Bia acompanha e destaca o cartão
  await call(ana.page, 'POST', `/tasks/${task.id}/move`, { columnId: b.columns[2].id, afterTaskId: null, version: task.version })
  await expect.poll(() => laneRefs(bia.page, 'Em revisão'), { timeout: 5000 }).toEqual([ref])
  await expect(bia.page.locator(`[data-task="${ref}"].touched`)).toBeVisible()

  // e uma tarefa nova da Bia aparece para a Ana
  await call(bia.page, 'POST', `/projects/${b.projectId}/tasks`, { title: 'Criada pela Bia', priority: 'LOW' })
  await expect(lane(ana.page, 'A fazer')).toContainText(['Criada pela Bia'], { timeout: 5000 })
})

test('edição em cima de uma versão velha avisa o conflito e não perde o texto', async ({ browser }) => {
  const ana = await person(browser)
  const b = await board(ana, ['Original'])
  await openBoard(ana, b)
  const page = ana.page
  await page.getByRole('button', { name: `Abrir ${b.key}-1: Original` }).click()
  const sheet = page.getByRole('dialog')
  await sheet.getByLabel('Título').fill('Minha versão')

  // outra pessoa salva antes (pela API, com a versão atual)
  const t = (await call<{ id: string; version: number }[]>(page, 'GET', `/projects/${b.projectId}/tasks`))[0]
  await call(page, 'PUT', `/tasks/${t.id}`, { title: 'Versão do colega', priority: 'LOW', version: t.version })

  await sheet.getByRole('button', { name: 'Salvar' }).click()
  await expect(sheet.getByRole('alert')).toContainText('Outra pessoa alterou esta tarefa')
  await expect(sheet.getByLabel('Título')).toHaveValue('Minha versão')
  await sheet.getByRole('button', { name: 'Ver a versão atual' }).click()
  await expect(sheet.getByLabel('Título')).toHaveValue('Versão do colega')
})

test('quem só lê não vê como criar nem arrastar', async ({ browser }) => {
  const ana = await person(browser)
  const leo = await person(browser, 'Leo Leitor')
  const b = await board(ana, ['Só olhar'])
  await addMember(b, leo, 'VIEWER')
  await openBoard(leo, b)
  await expect(leo.page.getByText('Você participa como leitor')).toBeVisible()
  await expect(leo.page.getByRole('button', { name: 'Nova tarefa' })).toHaveCount(0)
  await expect(leo.page.getByRole('button', { name: /^Mover / })).toHaveCount(0)
  await leo.page.getByRole('button', { name: `Abrir ${b.key}-1: Só olhar` }).click()
  await expect(leo.page.getByRole('dialog').getByLabel('Coluna')).toBeDisabled()
  await expect(leo.page.getByRole('dialog').getByRole('button', { name: 'Salvar' })).toHaveCount(0)
  // mas comenta
  await expect(leo.page.getByRole('dialog').getByLabel('Escrever comentário')).toBeVisible()
})
