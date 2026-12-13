import { expect, test } from '@playwright/test'
import { addMember, board, inviteLinkFor, openBoard, person } from './helpers'

test('comentário com @menção vira notificação para a pessoa mencionada', async ({ browser }) => {
  const ana = await person(browser, 'Ana Souza')
  const bia = await person(browser, 'Bia Ramos')
  const b = await board(ana, ['Revisar texto'])
  await addMember(b, bia, 'MEMBER')
  await openBoard(ana, b)

  await ana.page.getByRole('button', { name: `Abrir ${b.key}-1: Revisar texto` }).click()
  const sheet = ana.page.getByRole('dialog')
  await sheet.getByLabel('Escrever comentário').fill('@Bia Ramos pode revisar até sexta?')
  await sheet.getByRole('button', { name: 'Comentar' }).click()
  await expect(sheet.getByText('@Bia Ramos pode revisar até sexta?')).toBeVisible()

  await bia.page.goto('/')
  const bell = bia.page.getByRole('button', { name: /Notificações, \d+ não lida/ }).first()
  await expect(bell).toBeVisible()
  await bell.click()
  await bia.page.getByRole('button', { name: /mencionou você em/ }).click()
  // abre a tarefa certa
  await expect(bia.page.getByRole('dialog', { name: `${b.key}-1: Revisar texto` })).toBeVisible()
})

test('anexar arquivo, ver na lista e baixar; tipo falso é recusado', async ({ browser }) => {
  const ana = await person(browser)
  const b = await board(ana, ['Com anexo'])
  await openBoard(ana, b)
  const page = ana.page
  await page.getByRole('button', { name: `Abrir ${b.key}-1: Com anexo` }).click()
  const sheet = page.getByRole('dialog')

  await sheet.getByLabel('Escolher arquivo para anexar').setInputFiles({
    name: 'notas.txt',
    mimeType: 'text/plain',
    buffer: Buffer.from('Reunião de quinta: aprovar o layout.'),
  })
  await expect(sheet.getByText('notas.txt', { exact: true })).toBeVisible()
  const download = page.waitForEvent('download')
  await sheet.getByRole('link', { name: 'Baixar notas.txt' }).click()
  expect((await download).suggestedFilename()).toBe('notas.txt')

  // HTML com nome de imagem: o servidor confere os bytes e recusa
  await sheet.getByLabel('Escolher arquivo para anexar').setInputFiles({
    name: 'foto.png',
    mimeType: 'image/png',
    buffer: Buffer.from('<html><script>alert(1)</script></html>'),
  })
  await expect(page.getByText(/Tipo de arquivo não aceito/)).toBeVisible()
  await expect(sheet.getByText('foto.png', { exact: true })).toHaveCount(0)
})

test('convite pela tela: chega por e-mail e a pessoa entra na organização', async ({ browser }) => {
  const ana = await person(browser, 'Ana Dona')
  await board(ana)
  await ana.page.goto('/equipe')
  const email = `convidada-${Date.now()}@teste.com`
  await ana.page.getByLabel('E-mail').fill(email)
  await ana.page.getByRole('button', { name: 'Enviar convite' }).click()
  await expect(ana.page.getByText(email)).toBeVisible()

  // a convidada abre o link, cria a conta com o mesmo e-mail e aceita
  const guest = await (await browser.newContext({ locale: 'pt-BR' })).newPage()
  await guest.goto('/entrar')
  const link = await inviteLinkFor(guest, email)
  await guest.goto(link)
  await expect(guest.getByText(/convidou/)).toBeVisible()
  await guest.getByRole('link', { name: /Criar conta com/ }).click()
  await guest.getByLabel('Nome').fill('Carla Convidada')
  await guest.getByLabel('E-mail').fill(email)
  await guest.getByLabel('Senha').fill('senha-forte-123')
  await guest.getByRole('button', { name: 'Criar conta' }).click()
  await guest.getByRole('button', { name: /^Entrar em / }).click()
  await expect(guest.getByRole('heading', { name: 'Olá, Carla' })).toBeVisible()

  await ana.page.reload()
  await expect(ana.page.getByRole('main').getByText('Carla Convidada', { exact: true }).first()).toBeVisible()
})
