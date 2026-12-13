import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Link, Navigate, useLocation, useNavigate } from 'react-router'
import { z } from 'zod'
import { Logo, ThemeToggle } from '@/app/AppLayout'
import { FieldError } from '@/components/ui'
import { ApiError } from '@/lib/api'
import { useAuthMutation, useMe } from '@/lib/queries'

const loginSchema = z.object({
  email: z.string().trim().min(1, 'Informe o e-mail'),
  password: z.string().min(1, 'Informe a senha'),
})

const signupSchema = z.object({
  name: z.string().trim().min(1, 'Informe seu nome').max(120),
  email: z.email('E-mail inválido').max(254),
  password: z.string().min(8, 'A senha precisa ter pelo menos 8 caracteres').max(72),
})

type Form = { name?: string; email: string; password: string }

const demos = [
  { label: 'Ana (dona)', email: 'ana@mutirao.test' },
  { label: 'Bruno (admin)', email: 'bruno@mutirao.test' },
  { label: 'Diego (membro)', email: 'diego@mutirao.test' },
  { label: 'Elisa (leitora no site)', email: 'elisa@mutirao.test' },
]

/** Um pedaço de quadro desenhado com os estilos do app: mostra o produto, não um slogan. */
function BoardPreview() {
  const lanes = [
    { name: 'A fazer', cards: [['SITE-13', 'Política de privacidade', 'Vence amanhã']] },
    {
      name: 'Em andamento',
      cards: [
        ['SITE-10', 'Corrigir menu no Safari', 'Atrasada'],
        ['SITE-9', 'Blog: listagem', null],
      ],
    },
    { name: 'Concluído', cards: [['SITE-7', 'Formulário de contato', null]] },
  ]
  return (
    <div aria-hidden className="grid grid-cols-3 gap-3">
      {lanes.map((l, i) => (
        <div key={l.name} className="rounded-lg bg-sunken/70 p-2">
          <p className="mb-2 px-1 text-xs font-semibold text-ink-soft">{l.name}</p>
          <div className="space-y-2">
            {l.cards.map(([ref, title, due]) => (
              <div
                key={ref}
                className={`rounded-md border border-line bg-surface p-2.5 ${i === 1 && ref === 'SITE-9' ? 'touched-static' : ''}`}
              >
                <p className="text-[0.7rem] font-bold text-mata">{ref}</p>
                <p className="text-sm leading-snug font-semibold">{title}</p>
                {due && (
                  <span
                    className={`mt-1.5 inline-block rounded-sm px-1.5 py-0.5 text-[0.7rem] font-semibold ${due === 'Atrasada' ? 'bg-danger-soft text-danger' : 'bg-ipe-soft text-ipe-ink'}`}
                  >
                    {due}
                  </span>
                )}
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  )
}

export function AuthPage({ mode }: { mode: 'login' | 'signup' }) {
  const me = useMe()
  const navigate = useNavigate()
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/'
  const auth = useAuthMutation(mode)
  const signup = mode === 'signup'
  const form = useForm<Form>({ resolver: zodResolver(signup ? signupSchema : loginSchema) as never })
  const { errors } = form.formState

  if (me.data) return <Navigate to={from} replace />

  const submit = form.handleSubmit((values) =>
    auth.mutate(values as Record<string, string>, {
      onSuccess: () => navigate(from, { replace: true }),
      onError: (e) => {
        if (e instanceof ApiError) {
          for (const [field, message] of Object.entries(e.fieldErrors)) form.setError(field as keyof Form, { message })
        }
      },
    }),
  )

  const input = (name: keyof Form, label: string, type: string, autoComplete: string) => (
    <div>
      <label htmlFor={name} className="label">
        {label}
      </label>
      <input
        id={name}
        type={type}
        autoComplete={autoComplete}
        className="field"
        aria-invalid={!!errors[name]}
        aria-describedby={errors[name] ? `${name}-erro` : undefined}
        {...form.register(name)}
      />
      <FieldError id={`${name}-erro`} message={errors[name]?.message} />
    </div>
  )

  return (
    <div className="grid min-h-dvh lg:grid-cols-[1.15fr_1fr]">
      <section className="hidden flex-col justify-between border-r border-line bg-paper p-12 lg:flex">
        <Logo />
        <div className="max-w-xl">
          <p className="text-4xl leading-[1.1] font-bold tracking-tight">
            Todo mundo vê o mesmo quadro, na hora em que ele muda.
          </p>
          <p className="mt-4 max-w-md text-lg text-ink-soft">
            Projetos, tarefas e prazos da equipe num lugar só, com comentários, anexos e relatórios de quem está entregando o quê.
          </p>
          <div className="mt-10">
            <BoardPreview />
          </div>
        </div>
        <p className="text-sm text-ink-soft">Feito para equipes pequenas e médias.</p>
      </section>

      <section className="flex flex-col bg-surface px-5 py-8 sm:px-12">
        <div className="flex items-center justify-between lg:justify-end">
          <span className="lg:hidden">
            <Logo />
          </span>
          <ThemeToggle />
        </div>
        <div className="mx-auto my-auto w-full max-w-sm py-10">
          <h1 className="text-2xl font-bold">{signup ? 'Crie sua conta' : 'Entrar'}</h1>
          <p className="mt-1 text-ink-soft">
            {signup ? 'Depois você cria a sua organização ou aceita um convite.' : 'Continue de onde a equipe parou.'}
          </p>

          <form onSubmit={submit} noValidate className="mt-8 space-y-4">
            {signup && input('name', 'Nome', 'text', 'name')}
            {input('email', 'E-mail', 'email', 'email')}
            {input('password', 'Senha', 'password', signup ? 'new-password' : 'current-password')}
            {!signup && (
              <p className="-mt-2 text-end text-sm">
                <Link to="/esqueci-senha" className="text-mata underline-offset-4 hover:underline">
                  Esqueci minha senha
                </Link>
              </p>
            )}
            {auth.isError && !(auth.error instanceof ApiError && Object.keys(auth.error.fieldErrors).length) && (
              <p role="alert" className="rounded-md bg-danger-soft px-3 py-2 text-danger">
                {auth.error instanceof ApiError ? auth.error.message : 'Não foi possível falar com o servidor.'}
              </p>
            )}
            <button type="submit" className="btn-primary w-full py-2.5" disabled={auth.isPending}>
              {auth.isPending ? 'Aguarde…' : signup ? 'Criar conta' : 'Entrar'}
            </button>
          </form>

          <p className="mt-6 text-center text-ink-soft">
            {signup ? 'Já tem conta? ' : 'Ainda não tem conta? '}
            <Link
              to={signup ? '/entrar' : '/cadastro'}
              state={{ from }}
              className="font-semibold text-mata underline-offset-4 hover:underline"
            >
              {signup ? 'Entrar' : 'Criar conta'}
            </Link>
          </p>

          {!signup && (
            <div className="mt-10 rounded-lg border border-dashed border-line p-4">
              <p className="text-sm text-ink-soft">Contas de demonstração do Estúdio Aurora (senha demo1234):</p>
              <div className="mt-3 flex flex-wrap gap-2">
                {demos.map((d) => (
                  <button
                    key={d.email}
                    type="button"
                    className="btn-ghost px-2.5 py-1.5 text-xs"
                    onClick={() => {
                      form.setValue('email', d.email)
                      form.setValue('password', 'demo1234')
                    }}
                  >
                    {d.label}
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      </section>
    </div>
  )
}
