import { writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { test, type Page } from '@playwright/test'
import { addMember, board, openBoard, person } from './helpers'

/**
 * Grava o GIF do README: duas pessoas no mesmo quadro; a da esquerda arrasta, a da direita vê mudar sozinho.
 * Não roda na bateria normal. Gerar:
 *   DEMO_GIF=1 npx playwright test e2e/demo-gif.spec.ts --project=desktop   (com o compose no ar)
 * e depois o comando do ffmpeg que este teste imprime (junta os dois vídeos lado a lado).
 */
test('gif de demonstração', async ({ browser, isMobile }) => {
  test.skip(!process.env.DEMO_GIF || isMobile, 'só sob demanda: DEMO_GIF=1')
  test.setTimeout(120_000)
  const size = { width: 900, height: 620 }
  const dir = resolve(import.meta.dirname, '../../docs/img/.video')
  const startAna = Date.now()
  const ana = await person(browser, 'Ana Souza', { viewport: size, recordVideo: { dir: `${dir}/ana`, size } })
  const startBia = Date.now()
  const bia = await person(browser, 'Bia Ramos', { viewport: size, recordVideo: { dir: `${dir}/bia`, size } })
  const b = await board(ana, ['Revisar contrato', 'Atualizar logotipo', 'Publicar post de lançamento'], { key: 'SITE', name: 'Site novo' })
  await addMember(b, bia, 'MEMBER')
  await openBoard(ana, b)
  await openBoard(bia, b)
  await bia.page.getByText('Ao vivo', { exact: true }).filter({ visible: true }).first().waitFor()
  const ready = Date.now()
  await ana.page.waitForTimeout(1200)

  // arraste devagar, para dar para acompanhar no GIF; mira o lado esquerdo da coluna (perto da borda o quadro rola sozinho)
  const drag = async (page: Page, ref: string, column: string) => {
    const from = (await page.locator(`[data-task="${ref}"]`).boundingBox())!
    const to = (await page.getByRole('region', { name: column, exact: true }).locator('ul').boundingBox())!
    await page.mouse.move(from.x + from.width / 2, from.y + 30)
    await page.mouse.down()
    await page.mouse.move(to.x + 40, to.y + 40, { steps: 30 })
    await page.waitForTimeout(250)
    await page.mouse.up()
  }
  await drag(ana.page, `${b.key}-2`, 'Em andamento')
  await bia.page.waitForTimeout(2600)
  await drag(ana.page, `${b.key}-1`, 'Em revisão')
  await bia.page.waitForTimeout(2800)

  await ana.page.context().close()
  await bia.page.context().close()
  // cada vídeo começa quando o contexto abre; corta tudo antes de os dois quadros estarem prontos
  const skip = (t: number) => ((ready - t) / 1000).toFixed(2)
  writeFileSync(`${dir}/corte.txt`, `${skip(startAna)} ${skip(startBia)}`)
  console.log(`vídeos em docs/img/.video (cortar ${skip(startAna)}s da Ana e ${skip(startBia)}s da Bia)`)
})
