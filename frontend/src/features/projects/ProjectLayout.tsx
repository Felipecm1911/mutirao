import { zodResolver } from '@hookform/resolvers/zod'
import { Plus, Search } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { NavLink, Outlet, useOutletContext, useParams, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { ErrorState, Loading, Modal } from '@/components/ui'
import { TaskDrawer } from '@/features/tasks/TaskDrawer'
import { TaskFields } from '@/features/tasks/TaskFields'
import { emptyTask, taskSchema, toBody, type TaskForm } from '@/features/tasks/taskSchema'
import { api, ApiError, path } from '@/lib/api'
import { priorities, priorityLabel, projectRoleLabel } from '@/lib/format'
import { useAction, useProject } from '@/lib/queries'
import type { Priority, Project, TaskDetail, TaskFilters } from '@/lib/types'

export type ProjectContext = {
  project: Project
  filters: TaskFilters
  openTask: (id: string) => void
  newTask: (columnId?: string) => void
}

export const useProjectContext = () => useOutletContext<ProjectContext>()

const FILTER_KEYS = ['q', 'assignee', 'label', 'priority', 'due'] as const

export function Filters({ project }: { project: Project }) {
  const [params, setParams] = useSearchParams()
  const set = (key: string, value: string) =>
    setParams(
      (p) => {
        if (value) p.set(key, value)
        else p.delete(key)
        return p
      },
      { replace: true },
    )
  const active = FILTER_KEYS.some((k) => params.get(k))
  const select = (key: string, label: string, options: [string, string][]) => (
    <div>
      <label htmlFor={`f-${key}`} className="sr-only">
        {label}
      </label>
      <select
        id={`f-${key}`}
        className="field w-auto py-1.5 text-sm"
        value={params.get(key) ?? ''}
        onChange={(e) => set(key, e.target.value)}
      >
        <option value="">{label}: todos</option>
        {options.map(([v, l]) => (
          <option key={v} value={v}>
            {l}
          </option>
        ))}
      </select>
    </div>
  )
  return (
    <div className="flex flex-wrap items-center gap-2" role="search" aria-label="Filtrar tarefas">
      <div className="relative">
        <Search className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-ink-soft" aria-hidden />
        <label htmlFor="f-q" className="sr-only">
          Buscar tarefa
        </label>
        <input
          id="f-q"
          type="search"
          className="field w-48 py-1.5 ps-8 text-sm"
          placeholder="Buscar ou SIGLA-12"
          value={params.get('q') ?? ''}
          onChange={(e) => set('q', e.target.value)}
        />
      </div>
      {select(
        'assignee',
        'Responsável',
        project.members.map((m) => [m.id, m.name]),
      )}
      {select(
        'label',
        'Etiqueta',
        project.labels.map((l) => [l.id, l.name]),
      )}
      {select(
        'priority',
        'Prioridade',
        priorities.map((p) => [p, priorityLabel[p]]),
      )}
      {select('due', 'Prazo', [
        ['overdue', 'Atrasadas'],
        ['week', 'Próximos 7 dias'],
        ['none', 'Sem prazo'],
      ])}
      {active && (
        <button
          className="text-sm font-semibold text-mata hover:underline"
          onClick={() =>
            setParams((p) => {
              FILTER_KEYS.forEach((k) => p.delete(k))
              return p
            })
          }
        >
          Limpar filtros
        </button>
      )}
    </div>
  )
}

function NewTask({
  project,
  columnId,
  onClose,
  onCreated,
}: {
  project: Project
  columnId?: string
  onClose: () => void
  onCreated: (id: string) => void
}) {
  const form = useForm<TaskForm>({ resolver: zodResolver(taskSchema), defaultValues: emptyTask(columnId) })
  const create = useAction(
    (v: TaskForm) => api<TaskDetail>(path`/projects/${project.id}/tasks`, { method: 'POST', body: toBody(v) }),
    { invalidate: [['project', project.id], ['org']], silent: true },
  )
  return (
    <form
      noValidate
      onSubmit={form.handleSubmit((v) =>
        create.mutate(v, {
          onSuccess: (t) => {
            toast.success(`${t.ref} criada`)
            onClose()
            onCreated(t.id)
          },
          onError: (e) => {
            if (e instanceof ApiError) {
              const fields = Object.entries(e.fieldErrors)
              fields.forEach(([f, m]) => form.setError(f as keyof TaskForm, { message: m }))
              if (!fields.length) toast.error(e.message)
            } else toast.error('Não foi possível falar com o servidor.')
          },
        }),
      )}
    >
      <TaskFields form={form} project={project} idPrefix="nova" />
      <div className="mt-6 flex justify-end gap-2">
        <button type="button" className="btn-ghost" onClick={onClose}>
          Cancelar
        </button>
        <button className="btn-primary" disabled={create.isPending}>
          {create.isPending ? 'Criando…' : 'Criar tarefa'}
        </button>
      </div>
    </form>
  )
}

export function ProjectLayout() {
  const { projectId } = useParams()
  const project = useProject(projectId)
  const [params, setParams] = useSearchParams()
  const [creating, setCreating] = useState<{ columnId?: string } | null>(null)

  const taskId = params.get('tarefa')
  const openTask = (id: string) =>
    setParams((p) => {
      p.set('tarefa', id)
      return p
    })
  const closeTask = () =>
    setParams((p) => {
      p.delete('tarefa')
      return p
    })

  if (project.isPending) return <Loading />
  if (project.isError) return <ErrorState error={project.error} onRetry={() => project.refetch()} />
  const p = project.data
  const canWrite = p.role !== 'VIEWER' && !p.archived
  const filters: TaskFilters = {
    q: params.get('q') ?? undefined,
    assignee: params.get('assignee') ?? undefined,
    label: params.get('label') ?? undefined,
    priority: (params.get('priority') as Priority) || undefined,
    due: params.get('due') ?? undefined,
  }
  const tabs = [
    { to: '', label: 'Quadro', end: true },
    { to: 'lista', label: 'Lista' },
    { to: 'atividade', label: 'Atividade' },
    { to: 'relatorios', label: 'Relatórios' },
    ...(p.role === 'MANAGER' ? [{ to: 'ajustes', label: 'Ajustes' }] : []),
  ]
  // mantém os filtros ao trocar de aba (o detalhe aberto não)
  const keep = new URLSearchParams(params)
  keep.delete('tarefa')
  const search = keep.toString() ? `?${keep}` : ''

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-sm text-ink-soft">
            <span className="me-2 font-bold text-mata">{p.key}</span>
            Você participa como {projectRoleLabel[p.role].toLowerCase()}
          </p>
          <h1 className="truncate text-2xl font-bold">{p.name}</h1>
        </div>
        {canWrite && (
          <button className="btn-primary" onClick={() => setCreating({})}>
            <Plus className="size-4" aria-hidden /> Nova tarefa
          </button>
        )}
      </div>
      {p.archived && (
        <p className="mb-4 rounded-md bg-ipe-soft px-3 py-2 text-sm text-ipe-ink">
          Projeto arquivado: dá para consultar tudo, mas nada pode ser alterado.
        </p>
      )}
      <nav aria-label="Seções do projeto" className="mb-5 flex gap-5 overflow-x-auto overflow-y-hidden border-b border-line">
        {tabs.map((t) => (
          <NavLink key={t.to} to={`/p/${p.id}${t.to ? `/${t.to}` : ''}${search}`} end={t.end} className="tab whitespace-nowrap">
            {t.label}
          </NavLink>
        ))}
      </nav>
      <Outlet
        context={
          {
            project: p,
            filters,
            openTask,
            newTask: (columnId?: string) => setCreating({ columnId }),
          } satisfies ProjectContext
        }
      />
      <TaskDrawer project={p} taskId={taskId} onClose={closeTask} />
      <Modal open={!!creating} onClose={() => setCreating(null)} title="Nova tarefa" wide>
        {creating && <NewTask project={p} columnId={creating.columnId} onClose={() => setCreating(null)} onCreated={openTask} />}
      </Modal>
    </div>
  )
}
