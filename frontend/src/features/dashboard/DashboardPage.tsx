import { Link } from 'react-router'
import { Avatar, DueChip, Empty, ErrorState, Loading, PriorityMark, Stat } from '@/components/ui'
import { daysFromToday, describeEvent, timeAgo } from '@/lib/format'
import { useCurrentOrg, useMe, useMyTasks, useOrgActivity, useProjects } from '@/lib/queries'
import type { TaskSummary } from '@/lib/types'

function group(tasks: TaskSummary[]) {
  const overdue: TaskSummary[] = []
  const week: TaskSummary[] = []
  const later: TaskSummary[] = []
  for (const t of tasks) {
    if (t.dueDate && daysFromToday(t.dueDate) < 0) overdue.push(t)
    else if (t.dueDate && daysFromToday(t.dueDate) <= 6) week.push(t)
    else later.push(t)
  }
  return { overdue, week, later }
}

function TaskRows({ title, tasks }: { title: string; tasks: TaskSummary[] }) {
  if (tasks.length === 0) return null
  return (
    <div>
      <h3 className="mb-1 text-sm font-semibold text-ink-soft">{title}</h3>
      <ul className="divide-y divide-line">
        {tasks.map((t) => (
          <li key={t.id}>
            <Link
              to={`/p/${t.projectId}?tarefa=${t.id}`}
              className="flex items-center gap-3 rounded-md px-2 py-2.5 hover:bg-sunken"
            >
              <PriorityMark value={t.priority} />
              <span className="w-16 shrink-0 text-xs font-bold text-mata">{t.ref}</span>
              <span className="min-w-0 flex-1 truncate font-medium">{t.title}</span>
              {t.dueDate && <DueChip dueDate={t.dueDate} completed={false} />}
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}

export function DashboardPage() {
  const me = useMe()
  const { org } = useCurrentOrg()
  const mine = useMyTasks(org?.id)
  const projects = useProjects(org?.id)
  const activity = useOrgActivity(org?.id)

  const groups = group(mine.data ?? [])
  const active = (projects.data ?? []).filter((p) => !p.archived)

  return (
    <div className="mx-auto max-w-6xl">
      <div className="mb-8">
        <p className="text-sm text-ink-soft">{org?.name}</p>
        <h1 className="text-2xl font-bold">Olá, {me.data?.name.split(' ')[0]}</h1>
      </div>

      <div className="mb-8 grid grid-cols-3 gap-6 border-y border-line py-5 sm:max-w-xl">
        <Stat value={mine.data?.length ?? '–'} label="tarefas suas abertas" />
        <Stat
          value={groups.overdue.length}
          label={groups.overdue.length === 1 ? 'atrasada' : 'atrasadas'}
          tone={groups.overdue.length ? 'danger' : undefined}
        />
        <Stat value={groups.week.length} label="vencem em 7 dias" tone={groups.week.length ? 'ipe' : undefined} />
      </div>

      <div className="grid gap-8 lg:grid-cols-[minmax(0,1.5fr)_minmax(0,1fr)]">
        <section aria-labelledby="minhas" className="space-y-5">
          <h2 id="minhas" className="text-lg font-bold">
            Suas tarefas
          </h2>
          {mine.isPending ? (
            <Loading />
          ) : mine.isError ? (
            <ErrorState error={mine.error} onRetry={() => mine.refetch()} />
          ) : mine.data.length === 0 ? (
            <Empty>Nenhuma tarefa aberta com você. Quando alguém te atribuir uma, ela aparece aqui.</Empty>
          ) : (
            <>
              <TaskRows title="Atrasadas" tasks={groups.overdue} />
              <TaskRows title="Próximos 7 dias" tasks={groups.week} />
              <TaskRows title="Depois ou sem prazo" tasks={groups.later} />
            </>
          )}
        </section>

        <div className="space-y-8">
          <section aria-labelledby="andamento">
            <div className="mb-3 flex items-baseline justify-between">
              <h2 id="andamento" className="text-lg font-bold">
                Projetos
              </h2>
              <Link to="/projetos" className="text-sm font-semibold text-mata hover:underline">
                Ver todos
              </Link>
            </div>
            {projects.isPending ? (
              <Loading />
            ) : active.length === 0 ? (
              <Empty
                action={
                  <Link to="/projetos" className="btn-primary">
                    Criar projeto
                  </Link>
                }
              >
                Nenhum projeto ativo ainda.
              </Empty>
            ) : (
              <ul className="space-y-4">
                {active.map((p) => {
                  const pct = p.total ? Math.round((100 * p.done) / p.total) : 0
                  return (
                    <li key={p.id}>
                      <Link to={`/p/${p.id}`} className="group block">
                        <span className="flex items-baseline justify-between gap-3">
                          <span className="truncate font-semibold group-hover:underline">{p.name}</span>
                          <span className="shrink-0 text-sm text-ink-soft tabular-nums">
                            {p.done}/{p.total}
                          </span>
                        </span>
                        <span
                          className="mt-1.5 block h-1.5 overflow-hidden rounded-full bg-sunken"
                          role="progressbar"
                          aria-label={`Progresso de ${p.name}`}
                          aria-valuenow={pct}
                          aria-valuemin={0}
                          aria-valuemax={100}
                        >
                          <span className="block h-full rounded-full bg-mata" style={{ width: `${pct}%` }} />
                        </span>
                        {p.overdue > 0 && (
                          <span className="mt-1 block text-xs font-semibold text-danger">
                            {p.overdue} {p.overdue === 1 ? 'atrasada' : 'atrasadas'}
                          </span>
                        )}
                      </Link>
                    </li>
                  )
                })}
              </ul>
            )}
          </section>

          <section aria-labelledby="atividade">
            <h2 id="atividade" className="mb-3 text-lg font-bold">
              O que mudou
            </h2>
            {activity.isPending ? (
              <Loading />
            ) : !activity.data?.length ? (
              <p className="text-ink-soft">Ainda nada por aqui.</p>
            ) : (
              <ol className="space-y-3">
                {activity.data.map((e) => (
                  <li key={e.id} className="flex gap-2.5 text-sm">
                    <Avatar id={e.actorId} name={e.actorName} size="sm" />
                    <p className="min-w-0">
                      <span className="font-semibold">{e.actorName}</span> {describeEvent(e)}
                      <span className="block text-xs text-ink-soft">{timeAgo(e.at)}</span>
                    </p>
                  </li>
                ))}
              </ol>
            )}
          </section>
        </div>
      </div>
    </div>
  )
}
