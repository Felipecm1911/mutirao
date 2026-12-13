import { ArrowDown, ArrowUp, Trash2 } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Navigate, useNavigate } from 'react-router'
import { Avatar } from '@/components/ui'
import { useProjectContext } from '@/features/projects/ProjectLayout'
import { api, path } from '@/lib/api'
import { categoryLabel, projectRoleLabel } from '@/lib/format'
import { useAction, useOrg, useTeams } from '@/lib/queries'
import type { Category, Column, Label, Project, ProjectRole } from '@/lib/types'

const roles: ProjectRole[] = ['MANAGER', 'MEMBER', 'VIEWER']
const categories: Category[] = ['TODO', 'IN_PROGRESS', 'DONE']

function Section({ title, help, children }: { title: string; help?: string; children: ReactNode }) {
  return (
    <section className="grid gap-4 border-t border-line py-8 first:border-t-0 first:pt-0 md:grid-cols-[14rem_minmax(0,1fr)]">
      <div>
        <h2 className="font-bold">{title}</h2>
        {help && <p className="mt-1 text-sm text-ink-soft">{help}</p>}
      </div>
      <div className="min-w-0">{children}</div>
    </section>
  )
}

function Details({ project }: { project: Project }) {
  const [name, setName] = useState(project.name)
  const [description, setDescription] = useState(project.description)
  const save = useAction(
    () => api(path`/projects/${project.id}`, { method: 'PATCH', body: { name, description, version: project.version } }),
    { invalidate: [['project', project.id], ['org']], success: 'Projeto salvo' },
  )
  return (
    <form
      className="max-w-xl space-y-3"
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate(undefined)
      }}
    >
      <div>
        <label htmlFor="s-name" className="label">
          Nome
        </label>
        <input id="s-name" className="field" maxLength={120} value={name} onChange={(e) => setName(e.target.value)} />
      </div>
      <div>
        <label htmlFor="s-desc" className="label">
          Descrição
        </label>
        <textarea
          id="s-desc"
          rows={3}
          maxLength={2000}
          className="field"
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
      </div>
      <button className="btn-primary" disabled={!name.trim() || save.isPending}>
        Salvar
      </button>
    </form>
  )
}

function Members({ project }: { project: Project }) {
  const org = useOrg(project.orgId)
  const teams = useTeams(project.orgId)
  const [adding, setAdding] = useState('')
  const [team, setTeam] = useState('')
  const keys = [['project', project.id]]
  const setRole = useAction(
    (v: { userId: string; role: ProjectRole }) =>
      api(path`/projects/${project.id}/members/${v.userId}`, { method: 'PUT', body: { role: v.role } }),
    { invalidate: keys },
  )
  const remove = useAction((userId: string) => api(path`/projects/${project.id}/members/${userId}`, { method: 'DELETE' }), {
    invalidate: keys,
  })
  const addTeam = useAction((teamId: string) => api(path`/projects/${project.id}/teams/${teamId}`, { method: 'POST' }), {
    invalidate: keys,
    success: 'Equipe adicionada',
  })
  const outside = (org.data?.members ?? []).filter((m) => !project.members.some((p) => p.id === m.id))

  return (
    <div className="space-y-5">
      <ul className="divide-y divide-line rounded-lg border border-line">
        {project.members.map((m) => (
          <li key={m.id} className="flex flex-wrap items-center gap-3 px-3 py-2.5">
            <Avatar id={m.id} name={m.name} />
            <span className="min-w-0 flex-1">
              <span className="block truncate font-semibold">{m.name}</span>
              <span className="block truncate text-sm text-ink-soft">{m.email}</span>
            </span>
            <label htmlFor={`role-${m.id}`} className="sr-only">
              Papel de {m.name}
            </label>
            <select
              id={`role-${m.id}`}
              className="field w-auto py-1.5 text-sm"
              value={m.role}
              onChange={(e) => setRole.mutate({ userId: m.id, role: e.target.value as ProjectRole })}
            >
              {roles.map((r) => (
                <option key={r} value={r}>
                  {projectRoleLabel[r]}
                </option>
              ))}
            </select>
            <button
              className="icon-btn"
              aria-label={`Tirar ${m.name} do projeto`}
              onClick={() => {
                if (confirm(`Tirar ${m.name} do projeto? A pessoa deixa de ser responsável pelas tarefas dele.`))
                  remove.mutate(m.id)
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </button>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap items-end gap-2">
        <div>
          <label htmlFor="add-member" className="label">
            Adicionar pessoa da organização
          </label>
          <select id="add-member" className="field w-64" value={adding} onChange={(e) => setAdding(e.target.value)}>
            <option value="">Escolha…</option>
            {outside.map((m) => (
              <option key={m.id} value={m.id}>
                {m.name}
              </option>
            ))}
          </select>
        </div>
        <button
          className="btn-ghost"
          disabled={!adding}
          onClick={() => setRole.mutate({ userId: adding, role: 'MEMBER' }, { onSuccess: () => setAdding('') })}
        >
          Adicionar como membro
        </button>
      </div>
      {(teams.data?.length ?? 0) > 0 && (
        <div className="flex flex-wrap items-end gap-2">
          <div>
            <label htmlFor="add-team" className="label">
              Adicionar equipe inteira
            </label>
            <select id="add-team" className="field w-64" value={team} onChange={(e) => setTeam(e.target.value)}>
              <option value="">Escolha…</option>
              {teams.data?.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name} ({t.members.length})
                </option>
              ))}
            </select>
          </div>
          <button className="btn-ghost" disabled={!team} onClick={() => addTeam.mutate(team, { onSuccess: () => setTeam('') })}>
            Adicionar equipe
          </button>
        </div>
      )}
    </div>
  )
}

function ColumnRow({ project, column, index }: { project: Project; column: Column; index: number }) {
  const [name, setName] = useState(column.name)
  const [category, setCategory] = useState(column.category)
  const [wip, setWip] = useState(column.wipLimit?.toString() ?? '')
  const keys = [['project', project.id]]
  const save = useAction(
    () =>
      api(path`/columns/${column.id}`, {
        method: 'PATCH',
        body: { name, category, wipLimit: wip ? Number(wip) : null },
      }),
    { invalidate: keys, success: 'Coluna salva' },
  )
  const remove = useAction(() => api(path`/columns/${column.id}`, { method: 'DELETE' }), { invalidate: keys })
  const reorder = useAction(
    (ids: string[]) => api(path`/projects/${project.id}/columns/order`, { method: 'PUT', body: { ids } }),
    { invalidate: keys },
  )
  const shift = (delta: number) => {
    const ids = project.columns.map((c) => c.id)
    const [moved] = ids.splice(index, 1)
    ids.splice(index + delta, 0, moved)
    reorder.mutate(ids)
  }
  const dirty = name !== column.name || category !== column.category || wip !== (column.wipLimit?.toString() ?? '')

  return (
    <li className="flex flex-wrap items-end gap-2 px-3 py-3">
      <div className="flex flex-col">
        <button
          className="icon-btn size-7"
          aria-label={`Mover ${column.name} uma posição antes`}
          disabled={index === 0}
          onClick={() => shift(-1)}
        >
          <ArrowUp className="size-4" aria-hidden />
        </button>
        <button
          className="icon-btn size-7"
          aria-label={`Mover ${column.name} uma posição depois`}
          disabled={index === project.columns.length - 1}
          onClick={() => shift(1)}
        >
          <ArrowDown className="size-4" aria-hidden />
        </button>
      </div>
      <div className="min-w-40 flex-1">
        <label htmlFor={`c-name-${column.id}`} className="label">
          Nome
        </label>
        <input
          id={`c-name-${column.id}`}
          className="field"
          maxLength={40}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
      </div>
      <div>
        <label htmlFor={`c-cat-${column.id}`} className="label">
          Conta como
        </label>
        <select
          id={`c-cat-${column.id}`}
          className="field"
          value={category}
          onChange={(e) => setCategory(e.target.value as Category)}
        >
          {categories.map((c) => (
            <option key={c} value={c}>
              {categoryLabel[c]}
            </option>
          ))}
        </select>
      </div>
      <div className="w-24">
        <label htmlFor={`c-wip-${column.id}`} className="label">
          Limite
        </label>
        <input
          id={`c-wip-${column.id}`}
          type="number"
          min={1}
          max={999}
          className="field"
          placeholder="—"
          value={wip}
          onChange={(e) => setWip(e.target.value)}
        />
      </div>
      <button className="btn-ghost" disabled={!dirty || !name.trim() || save.isPending} onClick={() => save.mutate(undefined)}>
        Salvar
      </button>
      <button
        className="icon-btn"
        aria-label={`Apagar coluna ${column.name}`}
        onClick={() => {
          if (confirm(`Apagar a coluna ${column.name}? Só colunas vazias podem ser apagadas.`)) remove.mutate(undefined)
        }}
      >
        <Trash2 className="size-4" aria-hidden />
      </button>
    </li>
  )
}

function Columns({ project }: { project: Project }) {
  const [name, setName] = useState('')
  const [category, setCategory] = useState<Category>('IN_PROGRESS')
  const add = useAction(
    () => api(path`/projects/${project.id}/columns`, { method: 'POST', body: { name, category, wipLimit: null } }),
    { invalidate: [['project', project.id]] },
  )
  return (
    <div className="space-y-4">
      <ul className="divide-y divide-line rounded-lg border border-line">
        {project.columns.map((c, i) => (
          <ColumnRow key={`${c.id}-${c.name}-${c.category}-${c.wipLimit}`} project={project} column={c} index={i} />
        ))}
      </ul>
      <form
        className="flex flex-wrap items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          add.mutate(undefined, { onSuccess: () => setName('') })
        }}
      >
        <div>
          <label htmlFor="nova-coluna" className="label">
            Nova coluna
          </label>
          <input id="nova-coluna" className="field w-56" maxLength={40} value={name} onChange={(e) => setName(e.target.value)} />
        </div>
        <div>
          <label htmlFor="nova-coluna-cat" className="label">
            Conta como
          </label>
          <select
            id="nova-coluna-cat"
            className="field"
            value={category}
            onChange={(e) => setCategory(e.target.value as Category)}
          >
            {categories.map((c) => (
              <option key={c} value={c}>
                {categoryLabel[c]}
              </option>
            ))}
          </select>
        </div>
        <button className="btn-ghost" disabled={!name.trim() || add.isPending}>
          Adicionar coluna
        </button>
      </form>
    </div>
  )
}

function LabelRow({ project, label }: { project: Project; label: Label }) {
  const [name, setName] = useState(label.name)
  const [color, setColor] = useState(label.color)
  const keys = [['project', project.id]]
  const save = useAction(() => api(path`/labels/${label.id}`, { method: 'PATCH', body: { name, color } }), { invalidate: keys })
  const remove = useAction(() => api(path`/labels/${label.id}`, { method: 'DELETE' }), { invalidate: keys })
  return (
    <li className="flex items-center gap-2 px-3 py-2">
      <label htmlFor={`l-color-${label.id}`} className="sr-only">
        Cor de {label.name}
      </label>
      <input
        id={`l-color-${label.id}`}
        type="color"
        className="size-8 cursor-pointer rounded border border-line"
        value={color}
        onChange={(e) => setColor(e.target.value)}
      />
      <label htmlFor={`l-name-${label.id}`} className="sr-only">
        Nome da etiqueta
      </label>
      <input
        id={`l-name-${label.id}`}
        className="field flex-1"
        maxLength={30}
        value={name}
        onChange={(e) => setName(e.target.value)}
      />
      <button
        className="btn-ghost"
        disabled={(name === label.name && color === label.color) || !name.trim()}
        onClick={() => save.mutate(undefined)}
      >
        Salvar
      </button>
      <button
        className="icon-btn"
        aria-label={`Apagar etiqueta ${label.name}`}
        onClick={() => {
          if (confirm(`Apagar a etiqueta ${label.name}? Ela sai de todas as tarefas.`)) remove.mutate(undefined)
        }}
      >
        <Trash2 className="size-4" aria-hidden />
      </button>
    </li>
  )
}

function Labels({ project }: { project: Project }) {
  const [name, setName] = useState('')
  const [color, setColor] = useState('#3f6fc4')
  const add = useAction(() => api(path`/projects/${project.id}/labels`, { method: 'POST', body: { name, color } }), {
    invalidate: [['project', project.id]],
  })
  return (
    <div className="max-w-xl space-y-4">
      {project.labels.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line">
          {project.labels.map((l) => (
            <LabelRow key={`${l.id}-${l.name}-${l.color}`} project={project} label={l} />
          ))}
        </ul>
      )}
      <form
        className="flex items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          add.mutate(undefined, { onSuccess: () => setName('') })
        }}
      >
        <label htmlFor="nova-etiqueta-cor" className="sr-only">
          Cor
        </label>
        <input
          id="nova-etiqueta-cor"
          type="color"
          className="size-10 cursor-pointer rounded border border-line"
          value={color}
          onChange={(e) => setColor(e.target.value)}
        />
        <div className="flex-1">
          <label htmlFor="nova-etiqueta" className="label">
            Nova etiqueta
          </label>
          <input id="nova-etiqueta" className="field" maxLength={30} value={name} onChange={(e) => setName(e.target.value)} />
        </div>
        <button className="btn-ghost" disabled={!name.trim() || add.isPending}>
          Adicionar
        </button>
      </form>
    </div>
  )
}

function Danger({ project }: { project: Project }) {
  const navigate = useNavigate()
  const [confirmKey, setConfirmKey] = useState('')
  const archive = useAction(
    (archived: boolean) => api(path`/projects/${project.id}/archive`, { method: 'POST', body: { archived } }),
    { invalidate: [['project', project.id], ['org']] },
  )
  const remove = useAction(() => api(path`/projects/${project.id}`, { method: 'DELETE' }), {
    invalidate: [['org']],
    success: 'Projeto apagado',
  })
  return (
    <div className="max-w-xl space-y-6">
      <div>
        <button className="btn-ghost" onClick={() => archive.mutate(!project.archived)}>
          {project.archived ? 'Reativar projeto' : 'Arquivar projeto'}
        </button>
        <p className="mt-1 text-sm text-ink-soft">Arquivado, o projeto fica só para consulta e sai da barra lateral.</p>
      </div>
      <div>
        <label htmlFor="apagar" className="label">
          Para apagar de vez, digite a sigla {project.key}
        </label>
        <div className="flex gap-2">
          <input id="apagar" className="field w-40" value={confirmKey} onChange={(e) => setConfirmKey(e.target.value)} />
          <button
            className="btn-danger"
            disabled={confirmKey.toUpperCase() !== project.key || remove.isPending}
            onClick={() => remove.mutate(undefined, { onSuccess: () => navigate('/projetos', { replace: true }) })}
          >
            Apagar projeto
          </button>
        </div>
        <p className="mt-1 text-sm text-ink-soft">
          Tarefas, comentários, anexos e histórico são apagados junto. Não dá para desfazer.
        </p>
      </div>
    </div>
  )
}

export function ProjectSettingsPage() {
  const { project } = useProjectContext()
  if (project.role !== 'MANAGER') return <Navigate to={`/p/${project.id}`} replace />
  return (
    <div className="max-w-5xl">
      <Section title="Projeto">
        <Details key={project.version} project={project} />
      </Section>
      <Section
        title="Pessoas"
        help="Gerentes mudam o quadro e as pessoas; membros criam e movem tarefas; leitores só consultam e comentam."
      >
        <Members project={project} />
      </Section>
      <Section
        title="Colunas do quadro"
        help="'Conta como concluído' marca a tarefa como entregue nos relatórios. O limite é um aviso, não uma trava."
      >
        <Columns project={project} />
      </Section>
      <Section title="Etiquetas">
        <Labels project={project} />
      </Section>
      <Section title="Arquivar ou apagar">
        <Danger project={project} />
      </Section>
    </div>
  )
}
