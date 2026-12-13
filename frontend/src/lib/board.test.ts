import { describe, expect, it } from 'vitest'
import { moveCard, overWip, toLanes } from './board'
import type { Column, TaskSummary } from './types'

const col = (id: string, wipLimit: number | null = null): Column => ({ id, name: id, position: 0, category: 'TODO', wipLimit })
const task = (id: string, columnId: string, position: number): TaskSummary => ({
  id,
  projectId: 'p',
  ref: `X-${id}`,
  number: position,
  title: id,
  columnId,
  position,
  priority: 'LOW',
  startDate: null,
  dueDate: null,
  completedAt: null,
  assigneeIds: [],
  labelIds: [],
  commentCount: 0,
  attachmentCount: 0,
  version: 0,
})

const ids = (lanes: ReturnType<typeof toLanes>, c: string) => lanes[c].map((t) => t.id)

describe('quadro', () => {
  const columns = [col('todo'), col('doing'), col('done')]
  const lanes = toLanes(columns, [task('b', 'todo', 2048), task('a', 'todo', 1024), task('c', 'doing', 1024)])

  it('agrupa por coluna na ordem da posição, com colunas vazias', () => {
    expect(ids(lanes, 'todo')).toEqual(['a', 'b'])
    expect(ids(lanes, 'doing')).toEqual(['c'])
    expect(ids(lanes, 'done')).toEqual([])
  })

  it('mover para o topo de outra coluna não tem vizinho de cima', () => {
    const r = moveCard(lanes, 'a', 'doing', 0)
    expect(ids(r.lanes, 'todo')).toEqual(['b'])
    expect(ids(r.lanes, 'doing')).toEqual(['a', 'c'])
    expect(r.lanes.doing[0].columnId).toBe('doing')
    expect(r.afterTaskId).toBeNull()
  })

  it('mover para o fim informa o último cartão como vizinho', () => {
    const r = moveCard(lanes, 'a', 'doing', 5)
    expect(ids(r.lanes, 'doing')).toEqual(['c', 'a'])
    expect(r.afterTaskId).toBe('c')
  })

  it('reordenar dentro da mesma coluna', () => {
    const r = moveCard(lanes, 'a', 'todo', 1)
    expect(ids(r.lanes, 'todo')).toEqual(['b', 'a'])
    expect(r.afterTaskId).toBe('b')
  })

  it('não muda nada para cartão ou coluna desconhecidos', () => {
    expect(moveCard(lanes, 'zzz', 'doing', 0).lanes).toBe(lanes)
    expect(moveCard(lanes, 'a', 'zzz', 0).lanes).toBe(lanes)
  })

  it('não altera o estado original', () => {
    moveCard(lanes, 'a', 'done', 0)
    expect(ids(lanes, 'todo')).toEqual(['a', 'b'])
  })

  it('limite WIP é ultrapassado só acima do número', () => {
    expect(overWip(col('x', 2), 2)).toBe(false)
    expect(overWip(col('x', 2), 3)).toBe(true)
    expect(overWip(col('x'), 99)).toBe(false)
  })
})
