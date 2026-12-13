import { Pencil, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { Avatar, Empty, ErrorState, Loading, Modal } from '@/components/ui'
import { CreateOrgPage } from '@/features/orgs/CreateOrgPage'
import { api, path } from '@/lib/api'
import { orgRoleLabel } from '@/lib/format'
import { useAction, useCurrentOrg, useInvites, useMe, useOrg, useTeams } from '@/lib/queries'
import type { OrgDetail, OrgRole, Team } from '@/lib/types'

function People({ org }: { org: OrgDetail }) {
  const me = useMe()
  const isAdmin = org.role !== 'MEMBER'
  const isOwner = org.role === 'OWNER'
  const keys = [['org', org.id], ['orgs']]
  const setRole = useAction(
    (v: { id: string; role: OrgRole }) => api(path`/orgs/${org.id}/members/${v.id}`, { method: 'PATCH', body: { role: v.role } }),
    { invalidate: keys },
  )
  const remove = useAction((id: string) => api(path`/orgs/${org.id}/members/${id}`, { method: 'DELETE' }), {
    invalidate: [['org'], ['orgs']],
  })

  return (
    <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
      {org.members.map((m) => {
        const self = m.id === me.data?.id
        return (
          <li key={m.id} className="flex flex-wrap items-center gap-3 px-3 py-2.5">
            <Avatar id={m.id} name={m.name} />
            <span className="min-w-0 flex-1">
              <span className="block truncate font-semibold">
                {m.name} {self && <span className="font-normal text-ink-soft">(você)</span>}
              </span>
              <span className="block truncate text-sm text-ink-soft">{m.email}</span>
            </span>
            {isOwner ? (
              <>
                <label htmlFor={`org-role-${m.id}`} className="sr-only">
                  Papel de {m.name}
                </label>
                <select
                  id={`org-role-${m.id}`}
                  className="field w-auto py-1.5 text-sm"
                  value={m.role}
                  onChange={(e) => setRole.mutate({ id: m.id, role: e.target.value as OrgRole })}
                >
                  {(['OWNER', 'ADMIN', 'MEMBER'] as OrgRole[]).map((r) => (
                    <option key={r} value={r}>
                      {orgRoleLabel[r]}
                    </option>
                  ))}
                </select>
              </>
            ) : (
              <span className="text-sm text-ink-soft">{orgRoleLabel[m.role]}</span>
            )}
            {(self || (isAdmin && (m.role !== 'OWNER' || isOwner))) && (
              <button
                className={self ? 'btn-ghost py-1.5' : 'icon-btn'}
                aria-label={self ? undefined : `Remover ${m.name} da organização`}
                onClick={() => {
                  const msg = self
                    ? `Sair de ${org.name}? Você perde o acesso a todos os projetos dela.`
                    : `Remover ${m.name}? A pessoa sai de todas as equipes e projetos de ${org.name}.`
                  if (confirm(msg)) remove.mutate(m.id)
                }}
              >
                {self ? 'Sair' : <Trash2 className="size-4" aria-hidden />}
              </button>
            )}
          </li>
        )
      })}
    </ul>
  )
}

function Invites({ org }: { org: OrgDetail }) {
  const invites = useInvites(org.id, true)
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<OrgRole>('MEMBER')
  const keys = [['org', org.id, 'invites']]
  const send = useAction(() => api(path`/orgs/${org.id}/invites`, { method: 'POST', body: { email, role } }), {
    invalidate: keys,
    success: 'Convite enviado por e-mail',
  })
  const revoke = useAction((id: string) => api(path`/invites/${id}`, { method: 'DELETE' }), { invalidate: keys })

  return (
    <div className="space-y-4">
      <form
        className="flex flex-wrap items-end gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          send.mutate(undefined, { onSuccess: () => setEmail('') })
        }}
      >
        <div className="min-w-56 flex-1">
          <label htmlFor="convite-email" className="label">
            E-mail
          </label>
          <input id="convite-email" type="email" className="field" value={email} onChange={(e) => setEmail(e.target.value)} />
        </div>
        <div>
          <label htmlFor="convite-papel" className="label">
            Papel
          </label>
          <select id="convite-papel" className="field" value={role} onChange={(e) => setRole(e.target.value as OrgRole)}>
            <option value="MEMBER">Membro</option>
            <option value="ADMIN">Administrador</option>
          </select>
        </div>
        <button className="btn-primary" disabled={!email.trim() || send.isPending}>
          {send.isPending ? 'Enviando…' : 'Enviar convite'}
        </button>
      </form>
      {invites.data && invites.data.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {invites.data.map((i) => (
            <li key={i.id} className="flex items-center gap-3 px-3 py-2">
              <span className="min-w-0 flex-1">
                <span className="block truncate font-medium">{i.email}</span>
                <span className="text-sm text-ink-soft">
                  {orgRoleLabel[i.role]}, convidado por {i.invitedBy}. Vale até{' '}
                  {new Date(i.expiresAt).toLocaleDateString('pt-BR')}.
                </span>
              </span>
              <button className="btn-ghost py-1.5" onClick={() => revoke.mutate(i.id)}>
                Cancelar convite
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function TeamMembersDialog({ org, team, onClose }: { org: OrgDetail; team: Team; onClose: () => void }) {
  const [name, setName] = useState(team.name)
  const [description, setDescription] = useState(team.description)
  const [ids, setIds] = useState<string[]>(team.members.map((m) => m.id))
  const keys = [['org', org.id, 'teams']]
  const save = useAction(
    async () => {
      await api(path`/teams/${team.id}`, { method: 'PATCH', body: { name, description } })
      await api(path`/teams/${team.id}/members`, { method: 'PUT', body: { userIds: ids } })
    },
    { invalidate: keys, success: 'Equipe salva' },
  )
  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate(undefined, { onSuccess: onClose })
      }}
    >
      <div>
        <label htmlFor="team-name" className="label">
          Nome
        </label>
        <input id="team-name" className="field" maxLength={80} value={name} onChange={(e) => setName(e.target.value)} />
      </div>
      <div>
        <label htmlFor="team-desc" className="label">
          Descrição
        </label>
        <input
          id="team-desc"
          className="field"
          maxLength={500}
          value={description}
          onChange={(e) => setDescription(e.target.value)}
        />
      </div>
      <fieldset>
        <legend className="label">Pessoas</legend>
        <div className="max-h-64 space-y-1 overflow-y-auto">
          {org.members.map((m) => (
            <label key={m.id} className="flex items-center gap-3 rounded-md px-2 py-1.5 hover:bg-sunken">
              <input
                type="checkbox"
                className="size-4 accent-[var(--mata)]"
                checked={ids.includes(m.id)}
                onChange={(e) => setIds(e.target.checked ? [...ids, m.id] : ids.filter((x) => x !== m.id))}
              />
              <Avatar id={m.id} name={m.name} size="sm" />
              {m.name}
            </label>
          ))}
        </div>
      </fieldset>
      <div className="flex justify-end gap-2">
        <button type="button" className="btn-ghost" onClick={onClose}>
          Cancelar
        </button>
        <button className="btn-primary" disabled={!name.trim() || save.isPending}>
          Salvar equipe
        </button>
      </div>
    </form>
  )
}

function Teams({ org }: { org: OrgDetail }) {
  const teams = useTeams(org.id)
  const [editing, setEditing] = useState<Team | null>(null)
  const [name, setName] = useState('')
  const isAdmin = org.role !== 'MEMBER'
  const keys = [['org', org.id, 'teams']]
  const create = useAction(() => api(path`/orgs/${org.id}/teams`, { method: 'POST', body: { name } }), { invalidate: keys })
  const remove = useAction((id: string) => api(path`/teams/${id}`, { method: 'DELETE' }), { invalidate: keys })

  if (teams.isPending) return <Loading />
  if (teams.isError) return <ErrorState error={teams.error} />
  return (
    <div className="space-y-4">
      {teams.data.length === 0 ? (
        <Empty>Nenhuma equipe ainda. Equipes ajudam a colocar várias pessoas num projeto de uma vez.</Empty>
      ) : (
        <ul className="grid gap-3 sm:grid-cols-2">
          {teams.data.map((t) => (
            <li key={t.id} className="panel p-4">
              <div className="flex items-start gap-2">
                <div className="min-w-0 flex-1">
                  <h3 className="font-bold">{t.name}</h3>
                  {t.description && <p className="text-sm text-ink-soft">{t.description}</p>}
                </div>
                {isAdmin && (
                  <>
                    <button className="icon-btn" aria-label={`Editar equipe ${t.name}`} onClick={() => setEditing(t)}>
                      <Pencil className="size-4" aria-hidden />
                    </button>
                    <button
                      className="icon-btn"
                      aria-label={`Apagar equipe ${t.name}`}
                      onClick={() => {
                        if (confirm(`Apagar a equipe ${t.name}? As pessoas continuam na organização e nos projetos.`))
                          remove.mutate(t.id)
                      }}
                    >
                      <Trash2 className="size-4" aria-hidden />
                    </button>
                  </>
                )}
              </div>
              <ul className="mt-3 flex flex-wrap gap-2">
                {t.members.length === 0 && <li className="text-sm text-ink-soft">Sem pessoas.</li>}
                {t.members.map((m) => (
                  <li key={m.id} className="flex items-center gap-1.5 text-sm">
                    <Avatar id={m.id} name={m.name} size="sm" />
                    {m.name}
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      )}
      {isAdmin && (
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            create.mutate(undefined, { onSuccess: () => setName('') })
          }}
        >
          <div>
            <label htmlFor="nova-equipe" className="label">
              Nova equipe
            </label>
            <input
              id="nova-equipe"
              className="field w-64"
              maxLength={80}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </div>
          <button className="btn-ghost" disabled={!name.trim() || create.isPending}>
            Criar equipe
          </button>
        </form>
      )}
      <Modal open={!!editing} onClose={() => setEditing(null)} title={`Equipe ${editing?.name ?? ''}`}>
        {editing && <TeamMembersDialog org={org} team={editing} onClose={() => setEditing(null)} />}
      </Modal>
    </div>
  )
}

export function TeamsPage() {
  const { org: current } = useCurrentOrg()
  const org = useOrg(current?.id)
  const [newOrg, setNewOrg] = useState(false)
  if (org.isPending) return <Loading />
  if (org.isError) return <ErrorState error={org.error} onRetry={() => org.refetch()} />
  const o = org.data
  const isAdmin = o.role !== 'MEMBER'

  return (
    <div className="mx-auto max-w-4xl space-y-10">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-sm text-ink-soft">Você é {orgRoleLabel[o.role].toLowerCase()} desta organização</p>
          <h1 className="text-2xl font-bold">{o.name}</h1>
        </div>
        <button className="btn-ghost" onClick={() => setNewOrg(true)}>
          Criar outra organização
        </button>
      </div>

      <section aria-labelledby="pessoas" className="space-y-3">
        <h2 id="pessoas" className="text-lg font-bold">
          Pessoas ({o.members.length})
        </h2>
        <People org={o} />
        <p className="text-sm text-ink-soft">
          Membros veem só os projetos em que foram incluídos. Administradores veem e gerenciam todos, e convidam pessoas. O dono
          também muda os papéis.
        </p>
      </section>

      {isAdmin && (
        <section aria-labelledby="convites" className="space-y-3">
          <h2 id="convites" className="text-lg font-bold">
            Convidar
          </h2>
          <p className="text-sm text-ink-soft">
            A pessoa recebe um link por e-mail, válido por 7 dias, para entrar com esse mesmo e-mail.
          </p>
          <Invites org={o} />
        </section>
      )}

      <section aria-labelledby="equipes" className="space-y-3">
        <h2 id="equipes" className="text-lg font-bold">
          Equipes
        </h2>
        <Teams org={o} />
      </section>

      <Modal open={newOrg} onClose={() => setNewOrg(false)} title="Nova organização">
        <CreateOrgPage onDone={() => setNewOrg(false)} />
      </Modal>
    </div>
  )
}
