import type { ReactNode } from 'react'
import { Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { ErrorState, Loading, Stat } from '@/components/ui'
import { useProjectContext } from '@/features/projects/ProjectLayout'
import { path } from '@/lib/api'
import { priorityLabel, shortDate } from '@/lib/format'
import { useReport } from '@/lib/queries'

const DONE = 'var(--chart-done)'
const CREATED = 'var(--chart-created)'
const axis = { stroke: 'var(--line)', tick: { fill: 'var(--ink-soft)', fontSize: 12 }, tickLine: false }
const tooltip = {
  contentStyle: { background: 'var(--surface)', border: '1px solid var(--line)', borderRadius: 6, color: 'var(--ink)' },
  labelStyle: { color: 'var(--ink)', fontWeight: 600 },
  itemStyle: { color: 'var(--ink)' },
  cursor: { fill: 'var(--sunken)', stroke: 'var(--line)' },
}

/** Gráfico com título, legenda e a mesma informação em tabela (para leitor de tela e para conferir números). */
function ChartBlock({
  title,
  summary,
  children,
  table,
}: {
  title: string
  summary: string
  children: ReactNode
  table: ReactNode
}) {
  return (
    <section className="panel" aria-label={title}>
      <h2 className="font-bold">{title}</h2>
      <p className="mb-4 text-sm text-ink-soft">{summary}</p>
      <div className="h-64" aria-hidden>
        {children}
      </div>
      <details className="mt-3 text-sm">
        <summary className="cursor-pointer text-ink-soft">Ver como tabela</summary>
        <div className="mt-2 overflow-x-auto">{table}</div>
      </details>
    </section>
  )
}

function Table({ head, rows }: { head: string[]; rows: (string | number)[][] }) {
  return (
    <table className="w-full text-sm tabular-nums">
      <thead>
        <tr className="border-b border-line text-ink-soft">
          {head.map((h, i) => (
            <th key={h} scope="col" className={`px-2 py-1 font-semibold ${i ? 'text-end' : 'text-start'}`}>
              {h}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={String(r[0])} className="border-b border-line/60">
            {r.map((c, i) => (
              <td key={i} className={`px-2 py-1 ${i ? 'text-end' : ''}`}>
                {c}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  )
}

export function ReportsPage() {
  const { project } = useProjectContext()
  const report = useReport(project.id)

  if (report.isPending) return <Loading />
  if (report.isError) return <ErrorState error={report.error} onRetry={() => report.refetch()} />
  const r = report.data
  const t = r.totals
  const weekly = r.weekly.map((w) => ({ ...w, label: shortDate(w.start) }))
  const burnup = r.burnup.map((d) => ({ ...d, label: shortDate(d.date) }))
  const last4 = r.weekly.slice(-4).reduce((s, w) => s + w.completed, 0)
  const people = r.byAssignee.filter((a) => a.open + a.done > 0 || a.userId)
  const maxPerson = Math.max(1, ...people.map((a) => a.open + a.done))
  const maxColumn = Math.max(1, ...r.byColumn.map((c) => c.count))

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div className="grid flex-1 grid-cols-2 gap-6 sm:grid-cols-5">
          <Stat value={`${t.progress}%`} label="concluído" />
          <Stat value={t.open} label="abertas" />
          <Stat value={t.done} label="concluídas" />
          <Stat value={t.overdue} label="atrasadas" tone={t.overdue ? 'danger' : undefined} />
          <Stat value={t.dueThisWeek} label="vencem em 7 dias" tone={t.dueThisWeek ? 'ipe' : undefined} />
        </div>
        <a className="btn-ghost" href={`/api${path`/projects/${project.id}/tasks.csv`}`} download>
          Baixar planilha
        </a>
      </div>

      <div className="grid gap-6 xl:grid-cols-2">
        <ChartBlock
          title="Produtividade por semana"
          summary={`${last4} tarefas concluídas nas últimas 4 semanas. Barras lado a lado: criadas e concluídas em cada semana.`}
          table={
            <Table head={['Semana de', 'Criadas', 'Concluídas']} rows={weekly.map((w) => [w.label, w.created, w.completed])} />
          }
        >
          <ResponsiveContainer width="100%" height="100%">
            <BarChart accessibilityLayer={false} data={weekly} barGap={2} margin={{ top: 4, right: 4, left: -24, bottom: 0 }}>
              <CartesianGrid vertical={false} stroke="var(--line)" strokeOpacity={0.6} />
              <XAxis dataKey="label" {...axis} interval="preserveStartEnd" />
              <YAxis allowDecimals={false} {...axis} axisLine={false} />
              <Tooltip {...tooltip} />
              <Legend iconType="square" wrapperStyle={{ fontSize: 13, color: 'var(--ink)' }} />
              <Bar dataKey="created" name="Criadas" fill={CREATED} radius={[4, 4, 0, 0]} maxBarSize={14} />
              <Bar dataKey="completed" name="Concluídas" fill={DONE} radius={[4, 4, 0, 0]} maxBarSize={14} />
            </BarChart>
          </ResponsiveContainer>
        </ChartBlock>

        <ChartBlock
          title="Evolução nos últimos 30 dias"
          summary={`Total de tarefas e quantas já estavam concluídas em cada dia. Hoje: ${r.burnup.at(-1)?.done} de ${r.burnup.at(-1)?.total}.`}
          table={<Table head={['Dia', 'Total', 'Concluídas']} rows={burnup.map((d) => [d.label, d.total, d.done])} />}
        >
          <ResponsiveContainer width="100%" height="100%">
            <LineChart accessibilityLayer={false} data={burnup} margin={{ top: 4, right: 8, left: -24, bottom: 0 }}>
              <CartesianGrid vertical={false} stroke="var(--line)" strokeOpacity={0.6} />
              <XAxis dataKey="label" {...axis} interval={6} />
              <YAxis allowDecimals={false} {...axis} axisLine={false} />
              <Tooltip {...tooltip} />
              <Legend iconType="plainline" wrapperStyle={{ fontSize: 13, color: 'var(--ink)' }} />
              <Line
                type="monotone"
                dataKey="total"
                name="Total"
                stroke={CREATED}
                strokeWidth={2}
                dot={false}
                activeDot={{ r: 4 }}
              />
              <Line
                type="monotone"
                dataKey="done"
                name="Concluídas"
                stroke={DONE}
                strokeWidth={2}
                dot={false}
                activeDot={{ r: 4 }}
              />
            </LineChart>
          </ResponsiveContainer>
        </ChartBlock>
      </div>

      <div className="grid gap-6 xl:grid-cols-[1.4fr_1fr]">
        <section className="panel" aria-labelledby="por-pessoa">
          <h2 id="por-pessoa" className="font-bold">
            Distribuição por responsável
          </h2>
          <p className="mb-4 text-sm text-ink-soft">
            Tarefas concluídas e abertas de cada pessoa; atrasadas fazem parte das abertas.
          </p>
          <table className="w-full text-sm">
            <thead>
              <tr className="text-ink-soft">
                <th scope="col" className="pb-2 text-start font-semibold">
                  Pessoa
                </th>
                <th scope="col" className="w-2/5 pb-2 text-start font-semibold">
                  <span className="flex items-center gap-3">
                    <span className="flex items-center gap-1">
                      <span className="size-2.5 rounded-sm" style={{ background: DONE }} aria-hidden /> Concluídas
                    </span>
                    <span className="flex items-center gap-1">
                      <span className="size-2.5 rounded-sm" style={{ background: CREATED }} aria-hidden /> Abertas
                    </span>
                  </span>
                </th>
                <th scope="col" className="pb-2 text-end font-semibold">
                  Concl.
                </th>
                <th scope="col" className="pb-2 text-end font-semibold">
                  Abertas
                </th>
                <th scope="col" className="pb-2 text-end font-semibold">
                  Atrasadas
                </th>
              </tr>
            </thead>
            <tbody className="tabular-nums">
              {people.map((a) => (
                <tr key={a.userId ?? 'ninguem'} className="border-t border-line">
                  <th scope="row" className="py-2 pe-3 text-start font-medium">
                    {a.name ?? <span className="text-ink-soft">Sem responsável</span>}
                  </th>
                  <td className="py-2" aria-hidden>
                    <span className="flex h-2.5 gap-[2px]">
                      {a.done > 0 && (
                        <span className="rounded-s-sm" style={{ width: `${(100 * a.done) / maxPerson}%`, background: DONE }} />
                      )}
                      {a.open > 0 && (
                        <span className="rounded-e-sm" style={{ width: `${(100 * a.open) / maxPerson}%`, background: CREATED }} />
                      )}
                    </span>
                  </td>
                  <td className="py-2 text-end">{a.done}</td>
                  <td className="py-2 text-end">{a.open}</td>
                  <td className={`py-2 text-end ${a.overdue ? 'font-bold text-danger' : 'text-ink-soft'}`}>{a.overdue}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>

        <div className="space-y-6">
          <section className="panel" aria-labelledby="por-coluna">
            <h2 id="por-coluna" className="mb-3 font-bold">
              Tarefas por coluna
            </h2>
            <ul className="space-y-2.5">
              {r.byColumn.map((c) => (
                <li key={c.key} className="grid grid-cols-[7rem_1fr_2rem] items-center gap-3 text-sm">
                  <span className="truncate">{c.label}</span>
                  <span
                    className="h-2.5 rounded-e-sm"
                    aria-hidden
                    style={{ width: `${(100 * c.count) / maxColumn}%`, background: CREATED, minWidth: c.count ? 4 : 0 }}
                  />
                  <span className="text-end tabular-nums">{c.count}</span>
                </li>
              ))}
            </ul>
          </section>
          <section className="panel" aria-labelledby="por-prioridade">
            <h2 id="por-prioridade" className="mb-3 font-bold">
              Abertas por prioridade
            </h2>
            <dl className="grid grid-cols-4 gap-3">
              {r.byPriority.map((p) => (
                <div key={p.key}>
                  <dt className="text-sm text-ink-soft">{priorityLabel[p.key]}</dt>
                  <dd className="text-2xl font-bold tabular-nums">{p.count}</dd>
                </div>
              ))}
            </dl>
          </section>
        </div>
      </div>
    </div>
  )
}
