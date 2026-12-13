import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ThemeToggle } from '@/app/AppLayout'
import { api } from '@/lib/api'
import { meKey, useAction, useLogout, useMe } from '@/lib/queries'
import type { Me } from '@/lib/types'

export function ProfilePage() {
  const me = useMe()
  const qc = useQueryClient()
  const logout = useLogout()
  const [name, setName] = useState(me.data?.name ?? '')
  const save = useAction((n: string) => api<Me>('/auth/me', { method: 'PATCH', body: { name: n } }), {
    success: 'Nome atualizado',
    invalidate: [['org']],
  })

  return (
    <div className="mx-auto max-w-md space-y-8">
      <h1 className="text-2xl font-bold">Seu perfil</h1>
      <form
        className="space-y-3"
        onSubmit={(e) => {
          e.preventDefault()
          save.mutate(name, { onSuccess: (updated) => qc.setQueryData(meKey, updated) })
        }}
      >
        <div>
          <label htmlFor="perfil-nome" className="label">
            Nome
          </label>
          <input id="perfil-nome" className="field" maxLength={120} value={name} onChange={(e) => setName(e.target.value)} />
          <p className="mt-1 text-sm text-ink-soft">É como você aparece nos comentários, no histórico e nas @menções.</p>
        </div>
        <p className="text-sm">
          E-mail: <strong>{me.data?.email}</strong>
        </p>
        <button className="btn-primary" disabled={!name.trim() || name === me.data?.name || save.isPending}>
          Salvar
        </button>
      </form>
      <div className="flex items-center justify-between border-t border-line pt-6">
        <span>Tema claro ou escuro</span>
        <ThemeToggle />
      </div>
      <button className="btn-ghost w-full lg:hidden" onClick={() => logout.mutate()}>
        Sair
      </button>
    </div>
  )
}
