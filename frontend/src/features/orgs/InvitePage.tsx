import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { Logo, ThemeToggle } from '@/app/AppLayout'
import { ErrorState, Loading } from '@/components/ui'
import { api, qs } from '@/lib/api'
import { errorMessage, selectOrg, useAction, useLogout, useMe } from '@/lib/queries'
import type { InvitePreview } from '@/lib/types'

/** Abre pelo link do e-mail (/convite?token=...). Sem conta: cadastro/login e volta para cá. */
export function InvitePage() {
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const here = `/convite?token=${encodeURIComponent(token)}`
  const me = useMe()
  const logout = useLogout()
  const navigate = useNavigate()
  const preview = useQuery({
    queryKey: ['invite', token],
    queryFn: () => api<InvitePreview>('/invites/preview' + qs({ token })),
    enabled: !!token,
    retry: false,
  })
  const accept = useAction(() => api<{ orgId: string }>('/invites/accept', { method: 'POST', body: { token } }), {
    invalidate: [['orgs']],
    silent: true,
  })

  const body = () => {
    if (!token) return <p className="text-ink-soft">Este link está incompleto. Abra o link inteiro que chegou no e-mail.</p>
    if (preview.isPending || me.isPending) return <Loading />
    if (preview.isError) return <ErrorState error={preview.error} />
    const p = preview.data
    const wrongAccount = me.data && me.data.email !== p.email
    return (
      <>
        <p className="text-lg">
          {p.invitedBy} convidou <strong>{p.email}</strong> para a organização <strong>{p.orgName}</strong>.
        </p>
        {!me.data ? (
          <div className="mt-6 flex flex-wrap gap-2">
            <Link to="/cadastro" state={{ from: here }} className="btn-primary">
              Criar conta com {p.email}
            </Link>
            <Link to="/entrar" state={{ from: here }} className="btn-ghost">
              Já tenho conta
            </Link>
          </div>
        ) : wrongAccount ? (
          <div className="mt-6 space-y-3">
            <p className="rounded-md bg-ipe-soft px-3 py-2 text-ipe-ink">
              Você entrou como {me.data.email}. Este convite é para {p.email}.
            </p>
            <button className="btn-ghost" onClick={() => logout.mutate()}>
              Sair e entrar com a outra conta
            </button>
          </div>
        ) : (
          <div className="mt-6 space-y-3">
            {accept.isError && (
              <p role="alert" className="text-danger">
                {errorMessage(accept.error)}
              </p>
            )}
            <button
              className="btn-primary"
              disabled={accept.isPending}
              onClick={() =>
                accept.mutate(undefined, {
                  onSuccess: ({ orgId }) => {
                    selectOrg(orgId)
                    navigate('/', { replace: true })
                  },
                })
              }
            >
              {accept.isPending ? 'Entrando…' : `Entrar em ${p.orgName}`}
            </button>
          </div>
        )}
      </>
    )
  }

  return (
    <div className="flex min-h-dvh flex-col px-5 py-8 sm:px-12">
      <div className="flex items-center justify-between">
        <Logo />
        <ThemeToggle />
      </div>
      <main className="mx-auto my-auto w-full max-w-md py-10">
        <h1 className="mb-4 text-2xl font-bold">Convite</h1>
        {body()}
      </main>
    </div>
  )
}
