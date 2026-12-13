import type { Column, TaskSummary } from './types'

/** Cartões por coluna, na ordem do quadro. Coluna sem cartões aparece com lista vazia. */
export type Lanes = Record<string, TaskSummary[]>

export function toLanes(columns: Column[], tasks: TaskSummary[]): Lanes {
  const lanes: Lanes = Object.fromEntries(columns.map((c) => [c.id, [] as TaskSummary[]]))
  for (const t of [...tasks].sort((a, b) => a.position - b.position || a.number - b.number)) {
    lanes[t.columnId]?.push(t)
  }
  return lanes
}

export function laneOf(lanes: Lanes, taskId: string): string | undefined {
  return Object.keys(lanes).find((col) => lanes[col].some((t) => t.id === taskId))
}

/**
 * Move o cartão para `toColumn` na posição `toIndex` (contada sem o próprio cartão) e diz para a API
 * abaixo de qual cartão ele ficou (null = topo). A tela muda na hora; o servidor decide a posição final.
 */
export function moveCard(
  lanes: Lanes,
  taskId: string,
  toColumn: string,
  toIndex: number,
): { lanes: Lanes; afterTaskId: string | null } {
  const from = laneOf(lanes, taskId)
  if (!from || !lanes[toColumn]) return { lanes, afterTaskId: null }
  const card = lanes[from].find((t) => t.id === taskId)!
  const next: Lanes = { ...lanes, [from]: lanes[from].filter((t) => t.id !== taskId) }
  const target = [...next[toColumn]]
  const index = Math.max(0, Math.min(toIndex, target.length))
  target.splice(index, 0, { ...card, columnId: toColumn })
  next[toColumn] = target
  return { lanes: next, afterTaskId: index === 0 ? null : target[index - 1].id }
}

/** Coluna acima do limite WIP (o limite é um aviso, não uma trava). */
export function overWip(column: Column, count: number): boolean {
  return column.wipLimit !== null && count > column.wipLimit
}
