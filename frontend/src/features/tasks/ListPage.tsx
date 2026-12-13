import { useState } from 'react'
import { AvatarStack, DueChip, Empty, ErrorState, LabelChip, Loading, PriorityMark } from '@/components/ui'
import { Filters, useProjectContext } from '@/features/projects/ProjectLayout'
import { path } from '@/lib/api'
import { useTasks } from '@/lib/queries'
import type { TaskSummary } from '@/lib/types'

type Sort = 'number' | 'due' | 'priority'
const prioRank = { URGENT: 0, HIGH: 1, MEDIUM: 2, LOW: 3 }

const sorters: Record<Sort, (a: TaskSummary, b: TaskSummary) => number> = {
  number: (a, b) => b.number - a.number,
  due: (a, b) => (a.dueDate ?? '9999').localeCompare(b.dueDate ?? '9999') || a.number - b.number,
  priority: (a, b) => prioRank[a.priority] - prioRank[b.priority] || a.number - b.number,
}

export function ListPage() {
  const { project, filters, openTask } = useProjectContext()
  const [sort, setSort] = useState<Sort>('number')
  const [status, setStatus] = useState<'open' | 'done' | ''>('open')
  const tasks = useTasks(project.id, { ...filters, status: status || undefined })
  const column = (id: string) => project.columns.find((c) => c.id === id)?.name

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <Filters project={project} />
        <div className="ms-auto flex gap-2">
          <label htmlFor="l-status" className="sr-only">
            Situação
          </label>
          <select
            id="l-status"
            className="field w-auto py-1.5 text-sm"
            value={status}
            onChange={(e) => setStatus(e.target.value as typeof status)}
          >
            <option value="open">Abertas</option>
            <option value="done">Concluídas</option>
            <option value="">Todas</option>
          </select>
          <label htmlFor="l-sort" className="sr-only">
            Ordenar por
          </label>
          <select
            id="l-sort"
            className="field w-auto py-1.5 text-sm"
            value={sort}
            onChange={(e) => setSort(e.target.value as Sort)}
          >
            <option value="number">Mais recentes</option>
            <option value="due">Prazo mais próximo</option>
            <option value="priority">Prioridade</option>
          </select>
          <a className="btn-ghost py-1.5" href={`/api${path`/projects/${project.id}/tasks.csv`}`} download>
            Baixar planilha
          </a>
        </div>
      </div>
      {tasks.isPending ? (
        <Loading />
      ) : tasks.isError ? (
        <ErrorState error={tasks.error} onRetry={() => tasks.refetch()} />
      ) : tasks.data.length === 0 ? (
        <Empty>Nenhuma tarefa com estes filtros.</Empty>
      ) : (
        <div className="overflow-x-auto rounded-lg border border-line bg-surface">
          <table className="w-full min-w-[44rem] text-sm">
            <caption className="sr-only">Tarefas de {project.name}</caption>
            <thead className="border-b border-line text-start text-ink-soft">
              <tr>
                <th scope="col" className="px-3 py-2 text-start font-semibold">
                  Tarefa
                </th>
                <th scope="col" className="px-3 py-2 text-start font-semibold">
                  Coluna
                </th>
                <th scope="col" className="px-3 py-2 text-start font-semibold">
                  Prioridade
                </th>
                <th scope="col" className="px-3 py-2 text-start font-semibold">
                  Responsáveis
                </th>
                <th scope="col" className="px-3 py-2 text-start font-semibold">
                  Prazo
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {[...tasks.data].sort(sorters[sort]).map((t) => (
                <tr key={t.id} className="hover:bg-sunken">
                  <td className="px-3 py-2.5">
                    <button className="text-start" onClick={() => openTask(t.id)}>
                      <span className="me-2 text-xs font-bold text-mata">{t.ref}</span>
                      <span className="font-semibold hover:underline">{t.title}</span>
                    </button>
                    {t.labelIds.length > 0 && (
                      <span className="mt-1 flex flex-wrap gap-1">
                        {project.labels
                          .filter((l) => t.labelIds.includes(l.id))
                          .map((l) => (
                            <LabelChip key={l.id} label={l} />
                          ))}
                      </span>
                    )}
                  </td>
                  <td className="px-3 py-2.5 whitespace-nowrap">{column(t.columnId)}</td>
                  <td className="px-3 py-2.5">
                    <PriorityMark value={t.priority} withText />
                  </td>
                  <td className="px-3 py-2.5">
                    <AvatarStack people={project.members.filter((m) => t.assigneeIds.includes(m.id))} max={4} />
                  </td>
                  <td className="px-3 py-2.5 whitespace-nowrap">
                    {t.dueDate ? (
                      <DueChip dueDate={t.dueDate} completed={!!t.completedAt} />
                    ) : (
                      <span className="text-ink-soft">—</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
