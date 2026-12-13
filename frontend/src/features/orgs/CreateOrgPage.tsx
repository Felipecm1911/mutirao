import { useState } from 'react'
import { api } from '@/lib/api'
import { selectOrg, useAction } from '@/lib/queries'
import type { OrgDetail } from '@/lib/types'

/** Primeira tela de quem ainda não está em nenhuma organização (ou criação de mais uma). */
export function CreateOrgPage({ first = false, onDone }: { first?: boolean; onDone?: () => void }) {
  const [name, setName] = useState('')
  const create = useAction((n: string) => api<OrgDetail>('/orgs', { method: 'POST', body: { name: n } }), {
    invalidate: [['orgs']],
  })

  return (
    <div className={first ? 'mx-auto max-w-md py-10' : ''}>
      {first && (
        <>
          <h1 className="text-2xl font-bold">Crie a sua organização</h1>
          <p className="mt-2 text-ink-soft">
            É o espaço da sua empresa ou equipe: projetos, pessoas e relatórios ficam dentro dela. Se alguém já te convidou, abra
            o link do convite que chegou por e-mail.
          </p>
        </>
      )}
      <form
        className="mt-6 space-y-3"
        onSubmit={(e) => {
          e.preventDefault()
          create.mutate(name, {
            onSuccess: (org) => {
              selectOrg(org.id)
              onDone?.()
            },
          })
        }}
      >
        <div>
          <label htmlFor="org-name" className="label">
            Nome da organização
          </label>
          <input
            id="org-name"
            className="field"
            maxLength={120}
            placeholder="Ex.: Estúdio Aurora"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </div>
        <button className="btn-primary" disabled={create.isPending || !name.trim()}>
          {create.isPending ? 'Criando…' : 'Criar organização'}
        </button>
      </form>
    </div>
  )
}
