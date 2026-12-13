import { zodResolver } from '@hookform/resolvers/zod'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { z } from 'zod'
import { Empty, ErrorState, FieldError, Loading, Modal } from '@/components/ui'
import { api, ApiError, path } from '@/lib/api'
import { projectRoleLabel } from '@/lib/format'
import { useAction, useCurrentOrg, useProjects } from '@/lib/queries'
import type { Project, ProjectSummary } from '@/lib/types'

export const projectSchema = z.object({
  key: z
    .string()
    .trim()
    .regex(/^[A-Za-z][A-Za-z0-9]{1,9}$/, 'De 2 a 10 letras ou números, começando por letra'),
  name: z.string().trim().min(1, 'Informe o nome').max(120),
  description: z.string().max(2000).optional(),
})
type Form = z.infer<typeof projectSchema>

/** Sugere a sigla a partir do nome: "Novo site" → "NS", "Marketing" → "MARK". */
export function suggestKey(name: string): string {
  const words = name
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toUpperCase()
    .split(/[^A-Z0-9]+/)
    .filter(Boolean)
  if (words.length === 0) return ''
  const key =
    words.length === 1
      ? words[0].slice(0, 4)
      : words
          .map((w) => w[0])
          .join('')
          .slice(0, 6)
  return /^[A-Z]/.test(key) && key.length >= 2 ? key : ''
}

function NewProject({ orgId, onClose }: { orgId: string; onClose: () => void }) {
  const navigate = useNavigate()
  const form = useForm<Form>({ resolver: zodResolver(projectSchema) })
  const { errors } = form.formState
  const [keyTouched, setKeyTouched] = useState(false)
  const create = useAction((body: Form) => api<Project>(path`/orgs/${orgId}/projects`, { method: 'POST', body }), {
    invalidate: [['org', orgId]],
    silent: true,
  })

  return (
    <form
      noValidate
      className="space-y-4"
      onSubmit={form.handleSubmit((v) =>
        create.mutate(v, {
          onSuccess: (p) => {
            onClose()
            navigate(`/p/${p.id}`)
          },
          onError: (e) => {
            if (e instanceof ApiError && Object.keys(e.fieldErrors).length) {
              for (const [f, m] of Object.entries(e.fieldErrors)) form.setError(f as keyof Form, { message: m })
            } else form.setError('root', { message: e instanceof ApiError ? e.message : 'Não foi possível criar.' })
          },
        }),
      )}
    >
      <div>
        <label htmlFor="p-name" className="label">
          Nome
        </label>
        <input
          id="p-name"
          className="field"
          aria-invalid={!!errors.name}
          aria-describedby={errors.name ? 'p-name-erro' : undefined}
          {...form.register('name', {
            onChange: (e) => {
              if (!keyTouched) form.setValue('key', suggestKey(e.target.value))
            },
          })}
        />
        <FieldError id="p-name-erro" message={errors.name?.message} />
      </div>
      <div>
        <label htmlFor="p-key" className="label">
          Sigla
        </label>
        <input
          id="p-key"
          className="field w-40 uppercase"
          maxLength={10}
          aria-invalid={!!errors.key}
          aria-describedby={errors.key ? 'p-key-erro' : 'p-key-ajuda'}
          {...form.register('key', { onChange: () => setKeyTouched(true) })}
        />
        <p id="p-key-ajuda" className="mt-1 text-sm text-ink-soft">
          Vira o código das tarefas: SITE-1, SITE-2…
        </p>
        <FieldError id="p-key-erro" message={errors.key?.message} />
      </div>
      <div>
        <label htmlFor="p-desc" className="label">
          Descrição <span className="font-normal text-ink-soft">(opcional)</span>
        </label>
        <textarea id="p-desc" rows={3} className="field" {...form.register('description')} />
      </div>
      {errors.root && (
        <p role="alert" className="text-danger">
          {errors.root.message}
        </p>
      )}
      <div className="flex justify-end gap-2">
        <button type="button" className="btn-ghost" onClick={onClose}>
          Cancelar
        </button>
        <button className="btn-primary" disabled={create.isPending}>
          {create.isPending ? 'Criando…' : 'Criar projeto'}
        </button>
      </div>
    </form>
  )
}

function Row({ p }: { p: ProjectSummary }) {
  const pct = p.total ? Math.round((100 * p.done) / p.total) : 0
  return (
    <li>
      <Link
        to={`/p/${p.id}`}
        className="grid grid-cols-[4rem_minmax(0,1fr)] items-center gap-x-4 gap-y-1 px-3 py-3.5 hover:bg-sunken sm:grid-cols-[4rem_minmax(0,1fr)_10rem_7rem]"
      >
        <span className="text-sm font-bold text-mata">{p.key}</span>
        <span className="min-w-0">
          <span className="block truncate font-semibold">{p.name}</span>
          {p.description && <span className="block truncate text-sm text-ink-soft">{p.description}</span>}
        </span>
        <span className="col-start-2 flex items-center gap-2 sm:col-start-auto">
          <span className="h-1.5 flex-1 overflow-hidden rounded-full bg-sunken" aria-hidden>
            <span className="block h-full bg-mata" style={{ width: `${pct}%` }} />
          </span>
          <span className="w-16 text-end text-sm text-ink-soft tabular-nums">
            {p.done}/{p.total}
          </span>
        </span>
        <span className="col-start-2 text-sm text-ink-soft sm:col-start-auto sm:text-end">
          {projectRoleLabel[p.role]}
          {p.overdue > 0 && <span className="ms-2 font-semibold text-danger">{p.overdue} atras.</span>}
        </span>
      </Link>
    </li>
  )
}

export function ProjectsPage() {
  const { org } = useCurrentOrg()
  const projects = useProjects(org?.id)
  const [open, setOpen] = useState(false)
  const active = (projects.data ?? []).filter((p) => !p.archived)
  const archived = (projects.data ?? []).filter((p) => p.archived)

  return (
    <div className="mx-auto max-w-5xl">
      <div className="mb-6 flex flex-wrap items-end justify-between gap-3">
        <h1 className="text-2xl font-bold">Projetos</h1>
        <button className="btn-primary" onClick={() => setOpen(true)}>
          <Plus className="size-4" aria-hidden /> Novo projeto
        </button>
      </div>
      {projects.isPending ? (
        <Loading />
      ) : projects.isError ? (
        <ErrorState error={projects.error} onRetry={() => projects.refetch()} />
      ) : active.length === 0 && archived.length === 0 ? (
        <Empty
          action={
            <button className="btn-primary" onClick={() => setOpen(true)}>
              Criar o primeiro projeto
            </button>
          }
        >
          Você ainda não participa de nenhum projeto nesta organização.
        </Empty>
      ) : (
        <>
          <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
            {active.map((p) => (
              <Row key={p.id} p={p} />
            ))}
          </ul>
          {archived.length > 0 && (
            <details className="mt-8">
              <summary className="cursor-pointer font-semibold text-ink-soft">Arquivados ({archived.length})</summary>
              <ul className="mt-3 divide-y divide-line rounded-lg border border-line bg-surface opacity-80">
                {archived.map((p) => (
                  <Row key={p.id} p={p} />
                ))}
              </ul>
            </details>
          )}
        </>
      )}
      {org && (
        <Modal open={open} onClose={() => setOpen(false)} title="Novo projeto">
          <NewProject orgId={org.id} onClose={() => setOpen(false)} />
        </Modal>
      )}
    </div>
  )
}
