import { useMutation } from '@tanstack/react-query'
import { MailCheck } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { Logo, ThemeToggle } from '@/app/AppLayout'
import { api, ApiError } from '@/lib/api'

function Frame({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="flex min-h-dvh flex-col px-5 py-8 sm:px-12">
      <div className="flex items-center justify-between">
        <Link to="/entrar" aria-label="Mutirão, voltar para entrar">
          <Logo />
        </Link>
        <ThemeToggle />
      </div>
      <main className="mx-auto my-auto w-full max-w-sm py-10">
        <h1 className="text-3xl font-bold">{title}</h1>
        {children}
      </main>
    </div>
  )
}

const errorText = (e: unknown) =>
  e instanceof ApiError ? (Object.values(e.fieldErrors)[0] ?? e.message) : 'Não foi possível falar com o servidor.'

/** Pede o link. A resposta é a mesma exista ou não a conta (o servidor não revela quem está cadastrado). */
export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const send = useMutation({ mutationFn: () => api<void>('/auth/password/forgot', { method: 'POST', body: { email } }) })

  return (
    <Frame title="Esqueci minha senha">
      {send.isSuccess ? (
        <div role="status" className="mt-6 space-y-4">
          <p className="flex gap-3 rounded-2xl bg-right-soft p-4">
            <MailCheck className="mt-0.5 size-5 shrink-0" aria-hidden />
            <span>
              Se <strong>{email}</strong> tiver conta no Mutirão, enviamos um link para criar uma senha nova. Ele vale por 30
              minutos.
            </span>
          </p>
          <p className="text-ink-soft">Não chegou? Confira o spam ou peça de novo daqui a alguns minutos.</p>
          <Link to="/entrar" className="btn-ghost">
            Voltar para entrar
          </Link>
        </div>
      ) : (
        <form
          className="mt-6 space-y-4"
          onSubmit={(e) => {
            e.preventDefault()
            send.mutate()
          }}
        >
          <p className="text-ink-soft">Digite o e-mail da sua conta e mandamos um link para você escolher uma senha nova.</p>
          <div>
            <label htmlFor="forgot-email" className="label">
              E-mail
            </label>
            <input
              id="forgot-email"
              type="email"
              autoComplete="email"
              className="field"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </div>
          {send.isError && (
            <p role="alert" className="text-wrong">
              {errorText(send.error)}
            </p>
          )}
          <button className="btn-primary w-full" disabled={send.isPending || !email.trim()}>
            {send.isPending ? 'Enviando…' : 'Enviar link'}
          </button>
          <p className="text-center">
            <Link to="/entrar" className="font-bold text-mutirao underline-offset-4 hover:underline">
              Lembrei a senha
            </Link>
          </p>
        </form>
      )}
    </Frame>
  )
}

/** Abre pelo link do e-mail (?token=...) e troca a senha; depois disso as sessões abertas caem. */
export function ResetPasswordPage() {
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const reset = useMutation({
    mutationFn: () => api<void>('/auth/password/reset', { method: 'POST', body: { token, password } }),
    onSuccess: () => {
      toast.success('Senha trocada. Entre com a senha nova.')
      navigate('/entrar', { replace: true })
    },
  })
  const mismatch = confirm.length > 0 && confirm !== password

  if (!token) {
    return (
      <Frame title="Link incompleto">
        <p className="mt-4 text-ink-soft">Abra o link inteiro que chegou no e-mail, ou peça um novo.</p>
        <Link to="/esqueci-senha" className="btn-primary mt-6">
          Pedir novo link
        </Link>
      </Frame>
    )
  }

  return (
    <Frame title="Criar senha nova">
      <form
        className="mt-6 space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          if (!mismatch) reset.mutate()
        }}
      >
        <div>
          <label htmlFor="new-password" className="label">
            Senha nova
          </label>
          <input
            id="new-password"
            type="password"
            autoComplete="new-password"
            minLength={8}
            maxLength={72}
            className="field"
            aria-describedby="new-password-help"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <p id="new-password-help" className="mt-1 text-sm text-ink-soft">
            Pelo menos 8 caracteres.
          </p>
        </div>
        <div>
          <label htmlFor="confirm-password" className="label">
            Repita a senha
          </label>
          <input
            id="confirm-password"
            type="password"
            autoComplete="new-password"
            className="field"
            aria-invalid={mismatch}
            aria-describedby={mismatch ? 'confirm-erro' : undefined}
            value={confirm}
            onChange={(e) => setConfirm(e.target.value)}
          />
          {mismatch && (
            <p id="confirm-erro" className="mt-1 text-sm text-wrong">
              As duas senhas estão diferentes.
            </p>
          )}
        </div>
        {reset.isError && (
          <p role="alert" className="text-wrong">
            {errorText(reset.error)}{' '}
            <Link to="/esqueci-senha" className="font-bold underline">
              Pedir novo link
            </Link>
          </p>
        )}
        <button className="btn-primary w-full" disabled={reset.isPending || password.length < 8 || confirm !== password}>
          {reset.isPending ? 'Salvando…' : 'Salvar senha nova'}
        </button>
      </form>
    </Frame>
  )
}
