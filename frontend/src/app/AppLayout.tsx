import { FolderKanban, LayoutDashboard, LogOut, Moon, Sun, UserRound, Users } from 'lucide-react'
import { useState } from 'react'
import { Link, Navigate, NavLink, Outlet, useLocation } from 'react-router'
import { applyTheme, currentTheme, type Theme } from '@/app/theme'
import { ErrorState, Loading } from '@/components/ui'
import { NotificationBell } from '@/features/notifications/NotificationBell'
import { CreateOrgPage } from '@/features/orgs/CreateOrgPage'
import { selectOrg, useCurrentOrg, useLogout, useMe, useProjects } from '@/lib/queries'
import { useRealtime, type Connection } from '@/lib/realtime'

export function Logo({ withText = true }: { withText?: boolean }) {
  return (
    <span className="flex items-center gap-2 text-lg font-bold tracking-tight">
      <svg viewBox="0 0 32 32" className="size-7" aria-hidden>
        <rect width="32" height="32" rx="7" fill="var(--mata)" />
        <rect x="7" y="8" width="5" height="16" rx="1.5" fill="var(--mata-ink)" />
        <rect x="13.5" y="8" width="5" height="11" rx="1.5" fill="var(--mata-ink)" />
        <rect x="20" y="8" width="5" height="7" rx="1.5" fill="var(--ipe)" />
      </svg>
      {withText && 'Mutirão'}
    </span>
  )
}

export function ThemeToggle() {
  const [theme, setTheme] = useState<Theme>(currentTheme)
  const next = theme === 'dark' ? 'light' : 'dark'
  return (
    <button
      className="icon-btn"
      aria-label={next === 'dark' ? 'Usar tema escuro' : 'Usar tema claro'}
      onClick={() => {
        applyTheme(next, true)
        setTheme(next)
      }}
    >
      {theme === 'dark' ? <Sun className="size-5" aria-hidden /> : <Moon className="size-5" aria-hidden />}
    </button>
  )
}

const nav = [
  { to: '/', label: 'Painel', icon: LayoutDashboard },
  { to: '/projetos', label: 'Projetos', icon: FolderKanban },
  { to: '/equipe', label: 'Equipe', icon: Users },
]

const linkClass = ({ isActive }: { isActive: boolean }) =>
  `flex items-center gap-2.5 rounded-md px-2.5 py-2 text-sm font-semibold ${
    isActive ? 'bg-mata-soft text-ink' : 'text-ink-soft hover:bg-sunken hover:text-ink'
  }`

function LiveStatus({ state, compact = false }: { state: Connection; compact?: boolean }) {
  const text = { online: 'Ao vivo', connecting: 'Conectando…', offline: 'Sem conexão, tentando de novo' }[state]
  return (
    <span role="status" title={text} className={`flex items-center gap-1.5 text-xs text-ink-soft ${compact ? 'px-2' : ''}`}>
      <span
        className={`size-2 rounded-full ${state === 'online' ? 'bg-mata' : state === 'offline' ? 'bg-danger' : 'bg-ipe'}`}
        aria-hidden
      />
      <span className={compact ? 'sr-only' : ''}>{text}</span>
    </span>
  )
}

function Sidebar({ live }: { live: Connection }) {
  const me = useMe()
  const logout = useLogout()
  const { org, orgs } = useCurrentOrg()
  const projects = useProjects(org?.id)
  const active = (projects.data ?? []).filter((p) => !p.archived)

  return (
    <aside className="hidden h-dvh flex-col gap-5 overflow-y-auto border-r border-line bg-surface p-4 lg:sticky lg:top-0 lg:flex">
      <div className="flex items-center justify-between">
        <Link to="/" aria-label="Mutirão, ir para o painel">
          <Logo />
        </Link>
        <NotificationBell />
      </div>

      {orgs.data && orgs.data.length > 1 ? (
        <div>
          <label htmlFor="org-switch" className="label text-ink-soft">
            Organização
          </label>
          <select id="org-switch" className="field" value={org?.id} onChange={(e) => selectOrg(e.target.value)}>
            {orgs.data.map((o) => (
              <option key={o.id} value={o.id}>
                {o.name}
              </option>
            ))}
          </select>
        </div>
      ) : (
        <p className="truncate rounded-md bg-sunken px-2.5 py-2 text-sm font-semibold">{org?.name}</p>
      )}

      <nav aria-label="Principal" className="flex flex-col gap-0.5">
        {nav.map((i) => (
          <NavLink key={i.to} to={i.to} end={i.to === '/'} className={linkClass}>
            <i.icon className="size-4" aria-hidden />
            {i.label}
          </NavLink>
        ))}
      </nav>

      {active.length > 0 && (
        <nav aria-label="Seus projetos" className="flex flex-col gap-0.5">
          <p className="px-2.5 pb-1 text-xs font-semibold text-ink-soft">Seus projetos</p>
          {active.map((p) => (
            <NavLink key={p.id} to={`/p/${p.id}`} className={linkClass}>
              <span className="w-10 shrink-0 text-xs font-bold text-mata tabular-nums">{p.key}</span>
              <span className="truncate">{p.name}</span>
            </NavLink>
          ))}
        </nav>
      )}

      <div className="mt-auto space-y-3 border-t border-line pt-4">
        <LiveStatus state={live} />
        <div className="flex items-center gap-1">
          <NavLink to="/perfil" className={(s) => `${linkClass(s)} min-w-0 flex-1`}>
            <UserRound className="size-4 shrink-0" aria-hidden />
            <span className="truncate">{me.data?.name}</span>
          </NavLink>
          <ThemeToggle />
          <button className="icon-btn" aria-label="Sair" onClick={() => logout.mutate()}>
            <LogOut className="size-5" aria-hidden />
          </button>
        </div>
      </div>
    </aside>
  )
}

export function AppLayout() {
  const me = useMe()
  const location = useLocation()
  const live = useRealtime(me.data?.id)
  const { org, orgs } = useCurrentOrg()

  if (me.isPending) return <Loading />
  if (me.isError) return <ErrorState error={me.error} onRetry={() => me.refetch()} />
  if (!me.data) return <Navigate to="/entrar" replace state={{ from: location.pathname + location.search }} />
  if (orgs.isPending) return <Loading />
  if (orgs.isError) return <ErrorState error={orgs.error} onRetry={() => orgs.refetch()} />

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[16rem_minmax(0,1fr)]">
      <a href="#conteudo" className="btn-primary sr-only focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50">
        Pular para o conteúdo
      </a>
      <Sidebar live={live} />

      <header className="sticky top-0 z-30 flex items-center justify-between border-b border-line bg-surface px-4 py-2 lg:hidden">
        <Link to="/" aria-label="Mutirão, ir para o painel">
          <Logo />
        </Link>
        <div className="flex items-center gap-1">
          <LiveStatus state={live} compact />
          <NotificationBell />
          <ThemeToggle />
        </div>
      </header>

      <main id="conteudo" className="min-w-0 px-4 pt-6 pb-24 sm:px-6 lg:px-8 lg:pt-8 lg:pb-10">
        {org ? <Outlet /> : <CreateOrgPage first />}
      </main>

      <nav
        aria-label="Principal"
        className="fixed inset-x-0 bottom-0 z-30 flex border-t border-line bg-surface pb-[env(safe-area-inset-bottom)] lg:hidden"
      >
        {[...nav, { to: '/perfil', label: 'Perfil', icon: UserRound }].map((i) => (
          <NavLink
            key={i.to}
            to={i.to}
            end={i.to === '/'}
            className={({ isActive }) =>
              `flex flex-1 flex-col items-center gap-0.5 py-2 text-xs font-semibold ${isActive ? 'text-mata' : 'text-ink-soft'}`
            }
          >
            <i.icon className="size-5" aria-hidden />
            {i.label}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}
