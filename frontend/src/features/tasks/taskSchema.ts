import { z } from 'zod'
import type { Priority, TaskDetail } from '@/lib/types'

const date = z.union([z.literal(''), z.iso.date('Data inválida')])

/** Mesmas regras do servidor: título obrigatório até 200, descrição até 20 mil, início antes do prazo. */
export const taskSchema = z
  .object({
    title: z.string().trim().min(1, 'Informe o título').max(200, 'Até 200 caracteres'),
    description: z.string().max(20000, 'Até 20 mil caracteres'),
    priority: z.enum(['LOW', 'MEDIUM', 'HIGH', 'URGENT']),
    startDate: date,
    dueDate: date,
    assigneeIds: z.array(z.string()).max(20, 'Até 20 responsáveis'),
    labelIds: z.array(z.string()).max(20, 'Até 20 etiquetas'),
    columnId: z.string().optional(),
  })
  .refine((v) => !v.startDate || !v.dueDate || v.startDate <= v.dueDate, {
    message: 'O início precisa ser antes do prazo',
    path: ['dueDate'],
  })

export type TaskForm = z.infer<typeof taskSchema>

export const emptyTask = (columnId?: string): TaskForm => ({
  title: '',
  description: '',
  priority: 'MEDIUM' as Priority,
  startDate: '',
  dueDate: '',
  assigneeIds: [],
  labelIds: [],
  columnId,
})

export const fromTask = (t: TaskDetail): TaskForm => ({
  title: t.title,
  description: t.description,
  priority: t.priority,
  startDate: t.startDate ?? '',
  dueDate: t.dueDate ?? '',
  assigneeIds: t.assigneeIds,
  labelIds: t.labelIds,
})

/** Corpo para a API: datas vazias viram null. */
export const toBody = (v: TaskForm, version?: number) => ({
  ...v,
  title: v.title.trim(),
  startDate: v.startDate || null,
  dueDate: v.dueDate || null,
  ...(version === undefined ? {} : { version }),
})
