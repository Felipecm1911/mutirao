import { describe, expect, it } from 'vitest'
import { suggestKey } from '@/features/projects/ProjectsPage'
import { emptyTask, taskSchema, toBody } from './taskSchema'

describe('formulário de tarefa', () => {
  it('aceita o mínimo', () => {
    expect(taskSchema.safeParse({ ...emptyTask(), title: 'Fazer' }).success).toBe(true)
  })

  it('exige título e limita tamanhos', () => {
    const r = taskSchema.safeParse({ ...emptyTask(), title: '   ' })
    expect(r.success).toBe(false)
    expect(taskSchema.safeParse({ ...emptyTask(), title: 'x'.repeat(201) }).success).toBe(false)
  })

  it('início depois do prazo é erro no campo prazo', () => {
    const r = taskSchema.safeParse({ ...emptyTask(), title: 'x', startDate: '2026-05-10', dueDate: '2026-05-01' })
    expect(r.success).toBe(false)
    expect(r.error?.issues[0].path).toEqual(['dueDate'])
    expect(taskSchema.safeParse({ ...emptyTask(), title: 'x', startDate: '2026-05-01', dueDate: '2026-05-01' }).success).toBe(
      true,
    )
  })

  it('datas vazias vão como null e a versão só quando houver', () => {
    const body = toBody({ ...emptyTask(), title: ' T ', dueDate: '2026-05-01' }, 3)
    expect(body).toMatchObject({ title: 'T', startDate: null, dueDate: '2026-05-01', version: 3 })
    expect(toBody({ ...emptyTask(), title: 'T' })).not.toHaveProperty('version')
  })
})

describe('sigla sugerida', () => {
  it('iniciais de várias palavras ou o começo de uma', () => {
    expect(suggestKey('Novo site institucional')).toBe('NSI')
    expect(suggestKey('Marketing')).toBe('MARK')
    expect(suggestKey('Ação de verão')).toBe('ADV')
    expect(suggestKey('2026')).toBe('')
    expect(suggestKey('')).toBe('')
  })
})
