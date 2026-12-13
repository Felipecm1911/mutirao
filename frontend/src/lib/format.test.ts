import { describe, expect, it } from 'vitest'
import { daysFromToday, describeEvent, dueState, dueText, fileSize, initials, shortDate, timeAgo, todayIso } from './format'
import type { HistoryEvent } from './types'

// 15/03/2026 às 10h em Brasília (13h UTC)
const now = new Date('2026-03-15T13:00:00Z')

describe('datas', () => {
  it('hoje segue o fuso de Brasília, não o UTC', () => {
    // 01h UTC do dia 16 ainda é dia 15 em Brasília
    expect(todayIso(new Date('2026-03-16T01:00:00Z'))).toBe('2026-03-15')
  })

  it('conta dias a partir de hoje', () => {
    expect(daysFromToday('2026-03-15', now)).toBe(0)
    expect(daysFromToday('2026-03-18', now)).toBe(3)
    expect(daysFromToday('2026-03-10', now)).toBe(-5)
  })

  it('situação e texto do prazo', () => {
    expect(dueState('2026-03-14', false, now)).toBe('overdue')
    expect(dueText('2026-03-14', false, now)).toBe('Atrasada desde ontem')
    expect(dueText('2026-03-10', false, now)).toBe('Atrasada há 5 dias')
    expect(dueText('2026-03-15', false, now)).toBe('Vence hoje')
    expect(dueText('2026-03-16', false, now)).toBe('Vence amanhã')
    expect(dueState('2026-03-18', false, now)).toBe('soon')
    expect(dueState('2026-03-30', false, now)).toBe('later')
    expect(dueState('2026-03-01', true, now)).toBe('done')
    expect(dueText('2026-03-30', false, now)).toBe('Prazo 30 mar')
  })

  it('data curta mostra o ano só fora do ano atual', () => {
    expect(shortDate('2026-12-05', now)).toBe('5 dez')
    expect(shortDate('2027-01-05', now)).toBe('5 jan 2027')
  })

  it('tempo relativo', () => {
    expect(timeAgo('2026-03-15T12:59:30Z', now)).toBe('agora')
    expect(timeAgo('2026-03-15T12:30:00Z', now)).toBe('há 30 min')
    expect(timeAgo('2026-03-15T10:00:00Z', now)).toBe('há 3 h')
    expect(timeAgo('2026-03-14T10:00:00Z', now)).toBe('ontem')
    expect(timeAgo('2026-03-11T10:00:00Z', now)).toBe('há 4 dias')
  })
})

describe('textos', () => {
  it('iniciais', () => {
    expect(initials('Ana Paula Souza')).toBe('AS')
    expect(initials('bruno')).toBe('B')
    expect(initials('  ')).toBe('?')
  })

  it('tamanho de arquivo', () => {
    expect(fileSize(500)).toBe('500 B')
    expect(fileSize(2048)).toBe('2 KB')
    expect(fileSize(3.5 * 1024 * 1024)).toBe('3,5 MB')
  })

  const event = (type: HistoryEvent['type'], changes: HistoryEvent['changes']): HistoryEvent => ({
    id: 1,
    taskId: 't',
    taskRef: 'SITE-3',
    actorId: 'a',
    actorName: 'Ana',
    type,
    changes,
    at: '2026-03-15T12:00:00Z',
  })

  it('descreve o histórico em português', () => {
    expect(describeEvent(event('MOVED', [{ field: 'column', from: 'A fazer', to: 'Em andamento' }]))).toBe(
      'moveu SITE-3 de A fazer para Em andamento',
    )
    expect(
      describeEvent(
        event('UPDATED', [
          { field: 'priority', from: 'LOW', to: 'URGENT' },
          { field: 'description', from: null, to: null },
          { field: 'dueDate', from: null, to: '2026-03-20' },
        ]),
        false,
      ),
    ).toBe('mudou prioridade para Urgente, a descrição, prazo para 20 mar')
    expect(describeEvent(event('ATTACHED', [{ field: 'file', from: null, to: 'a.pdf' }]))).toBe('anexou a.pdf em SITE-3')
  })
})
