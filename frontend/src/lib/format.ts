import type { Category, HistoryEvent, OrgRole, Priority, ProjectRole } from './types'

export const priorityLabel: Record<Priority, string> = { URGENT: 'Urgente', HIGH: 'Alta', MEDIUM: 'Média', LOW: 'Baixa' }
export const priorities: Priority[] = ['URGENT', 'HIGH', 'MEDIUM', 'LOW']

export const orgRoleLabel: Record<OrgRole, string> = { OWNER: 'Dono', ADMIN: 'Administrador', MEMBER: 'Membro' }
export const projectRoleLabel: Record<ProjectRole, string> = { MANAGER: 'Gerente', MEMBER: 'Membro', VIEWER: 'Leitor' }
export const categoryLabel: Record<Category, string> = { TODO: 'A fazer', IN_PROGRESS: 'Em andamento', DONE: 'Concluído' }

const TZ = 'America/Sao_Paulo'

/** "2026-12-15" (data sem hora, como vem da API) → Date ao meio-dia local, sem pular de dia por fuso. */
export function parseDay(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d, 12)
}

/** Hoje no formato da API (aaaa-mm-dd), no fuso de Brasília. */
export function todayIso(now = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: TZ }).format(now)
}

/** Diferença em dias entre uma data da API e hoje (negativo = no passado). */
export function daysFromToday(iso: string, now = new Date()): number {
  return Math.round((parseDay(iso).getTime() - parseDay(todayIso(now)).getTime()) / 86_400_000)
}

/** "15 dez" (ou "15 dez 2027" fora do ano corrente). */
export function shortDate(iso: string, now = new Date()): string {
  const d = parseDay(iso)
  const sameYear = d.getFullYear() === parseDay(todayIso(now)).getFullYear()
  return new Intl.DateTimeFormat('pt-BR', { day: 'numeric', month: 'short', ...(sameYear ? {} : { year: 'numeric' }) })
    .format(d)
    .replace('.', '')
    .replace(' de ', ' ')
    .replace(' de ', ' ')
}

export type DueState = 'overdue' | 'today' | 'soon' | 'later' | 'done'

/** Situação do prazo: atrasada, vence hoje, nos próximos 3 dias, depois ou já concluída. */
export function dueState(dueDate: string, completed: boolean, now = new Date()): DueState {
  if (completed) return 'done'
  const days = daysFromToday(dueDate, now)
  if (days < 0) return 'overdue'
  if (days === 0) return 'today'
  if (days <= 3) return 'soon'
  return 'later'
}

export function dueText(dueDate: string, completed: boolean, now = new Date()): string {
  const state = dueState(dueDate, completed, now)
  const days = daysFromToday(dueDate, now)
  if (state === 'overdue') return days === -1 ? 'Atrasada desde ontem' : `Atrasada há ${-days} dias`
  if (state === 'today') return 'Vence hoje'
  if (days === 1 && !completed) return 'Vence amanhã'
  return `Prazo ${shortDate(dueDate, now)}`
}

/** "agora", "há 5 min", "há 3 h", "ontem", "há 4 dias", depois a data. */
export function timeAgo(iso: string, now = new Date()): string {
  const s = Math.max(0, (now.getTime() - new Date(iso).getTime()) / 1000)
  if (s < 60) return 'agora'
  if (s < 3600) return `há ${Math.floor(s / 60)} min`
  if (s < 86_400) return `há ${Math.floor(s / 3600)} h`
  const days = Math.floor(s / 86_400)
  if (days === 1) return 'ontem'
  if (days < 7) return `há ${days} dias`
  return new Intl.DateTimeFormat('pt-BR', { day: 'numeric', month: 'short', timeZone: TZ }).format(new Date(iso)).replace('.', '')
}

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) return '?'
  const first = parts[0][0]
  const last = parts.length > 1 ? parts[parts.length - 1][0] : ''
  return (first + last).toUpperCase()
}

export function fileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB`
}

const fieldLabel: Record<string, string> = {
  title: 'título',
  description: 'descrição',
  priority: 'prioridade',
  startDate: 'início',
  dueDate: 'prazo',
  assignees: 'responsáveis',
  labels: 'etiquetas',
}

function value(field: string, v: string | null): string {
  if (v === null || v === '') return 'vazio'
  if (field === 'priority') return priorityLabel[v as Priority] ?? v
  if (field === 'startDate' || field === 'dueDate') return shortDate(v)
  return v
}

/** Frase do histórico: "moveu SITE-3 de A fazer para Em andamento". */
export function describeEvent(e: HistoryEvent, withRef = true): string {
  const ref = withRef ? ` ${e.taskRef}` : ''
  const c = e.changes[0]
  switch (e.type) {
    case 'CREATED':
      return `criou${ref}`
    case 'MOVED':
      return `moveu${ref} de ${c?.from} para ${c?.to}`
    case 'COMMENTED':
      return `comentou em${withRef ? ref : ' esta tarefa'}`
    case 'COMMENT_DELETED':
      return `apagou um comentário${withRef ? ` de${ref}` : ''}`
    case 'ATTACHED':
      return `anexou ${c?.to}${withRef ? ` em${ref}` : ''}`
    case 'ATTACHMENT_DELETED':
      return `removeu o anexo ${c?.from}${withRef ? ` de${ref}` : ''}`
    case 'DELETED':
      return `apagou${ref} (${c?.from})`
    case 'UPDATED': {
      const parts = e.changes.map((ch) =>
        ch.field === 'description' ? 'a descrição' : `${fieldLabel[ch.field] ?? ch.field} para ${value(ch.field, ch.to)}`,
      )
      return `mudou ${parts.join(', ')}${withRef ? ` em${ref}` : ''}`
    }
  }
}
