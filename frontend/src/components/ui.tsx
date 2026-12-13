import { CircleAlert, LoaderCircle, X } from 'lucide-react'
import { useEffect, useRef, type ReactNode } from 'react'
import { ApiError } from '@/lib/api'
import { dueState, dueText, initials, priorityLabel } from '@/lib/format'
import type { Label, Priority } from '@/lib/types'

export function Loading({ label = 'Carregando' }: { label?: string }) {
  return (
    <div role="status" className="flex items-center gap-2 py-10 text-ink-soft">
      <LoaderCircle className="size-5 animate-spin" aria-hidden />
      {label}…
    </div>
  )
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  const message = error instanceof ApiError ? error.message : 'Não foi possível carregar. Verifique sua conexão.'
  return (
    <div role="alert" className="panel flex flex-wrap items-center gap-3 border-danger/40">
      <CircleAlert className="size-5 text-danger" aria-hidden />
      <p className="flex-1">{message}</p>
      {onRetry && (
        <button className="btn-ghost" onClick={onRetry}>
          Tentar de novo
        </button>
      )}
    </div>
  )
}

export function Empty({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return (
    <div className="rounded-lg border border-dashed border-line p-8 text-center text-ink-soft">
      <p>{children}</p>
      {action && <div className="mt-4">{action}</div>}
    </div>
  )
}

/** Mensagem de erro de campo, ligada ao input por aria-describedby. */
export function FieldError({ id, message }: { id: string; message?: string }) {
  if (!message) return null
  return (
    <p id={id} className="mt-1 text-sm text-danger">
      {message}
    </p>
  )
}

// cor estável por pessoa, a partir do id (mesma pessoa = mesma cor em todo o app)
const avatarHues = [152, 200, 28, 265, 340, 95, 180, 48]
function hue(id: string) {
  let h = 0
  for (const ch of id) h = (h * 31 + ch.charCodeAt(0)) >>> 0
  return avatarHues[h % avatarHues.length]
}

export function Avatar({ id, name, size = 'md' }: { id: string; name: string; size?: 'sm' | 'md' }) {
  const h = hue(id)
  return (
    <span
      title={name}
      className={`avatar inline-grid shrink-0 place-items-center rounded-full font-bold ${size === 'sm' ? 'size-6 text-[0.65rem]' : 'size-8 text-xs'}`}
      style={{ ['--h' as string]: h }}
    >
      <span aria-hidden>{initials(name)}</span>
      <span className="sr-only">{name}</span>
    </span>
  )
}

export function AvatarStack({ people, max = 3 }: { people: { id: string; name: string }[]; max?: number }) {
  if (people.length === 0) return null
  const extra = people.length - max
  return (
    <span className="flex -space-x-1.5">
      {people.slice(0, max).map((p) => (
        <span key={p.id} className="rounded-full ring-2 ring-surface">
          <Avatar id={p.id} name={p.name} size="sm" />
        </span>
      ))}
      {extra > 0 && (
        <span className="grid size-6 place-items-center rounded-full bg-sunken text-[0.65rem] font-bold ring-2 ring-surface">
          +{extra}
        </span>
      )}
    </span>
  )
}

/** Prioridade como barras (1 a 4), além do texto: a cor nunca é a única pista. */
export function PriorityMark({ value, withText = false }: { value: Priority; withText?: boolean }) {
  const level = { LOW: 1, MEDIUM: 2, HIGH: 3, URGENT: 4 }[value]
  return (
    <span className={`inline-flex items-center gap-1.5 prio-${value.toLowerCase()}`} title={`Prioridade ${priorityLabel[value]}`}>
      <span className="flex h-3 items-end gap-[2px]" aria-hidden>
        {[1, 2, 3, 4].map((i) => (
          <span
            key={i}
            className={`w-[3px] rounded-sm ${i <= level ? 'bg-current' : 'bg-line'}`}
            style={{ height: `${i * 25}%` }}
          />
        ))}
      </span>
      {withText ? (
        <span className="text-sm">{priorityLabel[value]}</span>
      ) : (
        <span className="sr-only">Prioridade {priorityLabel[value]}</span>
      )}
    </span>
  )
}

export function LabelChip({ label }: { label: Label }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-sm bg-sunken px-1.5 py-0.5 text-xs font-semibold text-ink">
      <span className="size-2 rounded-full" style={{ background: label.color }} aria-hidden />
      {label.name}
    </span>
  )
}

export function DueChip({ dueDate, completed }: { dueDate: string; completed: boolean }) {
  const state = dueState(dueDate, completed)
  const style = {
    overdue: 'bg-danger-soft text-danger',
    today: 'bg-ipe-soft text-ipe-ink',
    soon: 'bg-ipe-soft text-ipe-ink',
    later: 'text-ink-soft',
    done: 'text-ink-soft line-through',
  }[state]
  return <span className={`rounded-sm px-1.5 py-0.5 text-xs font-semibold ${style}`}>{dueText(dueDate, completed)}</span>
}

/**
 * Janela modal nativa (<dialog>): prende o foco, fecha no Esc e devolve o foco a quem abriu.
 * `side` vira um painel encostado à direita (detalhe da tarefa).
 */
export function Modal({
  open,
  onClose,
  title,
  children,
  side = false,
  wide = false,
}: {
  open: boolean
  onClose: () => void
  title: string
  children: ReactNode
  side?: boolean
  wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    if (!open && d.open) d.close()
  }, [open])
  return (
    <dialog
      ref={ref}
      aria-label={title}
      onClose={onClose}
      onClick={(e) => {
        if (e.target === ref.current) onClose() // clique no fundo
      }}
      className={side ? 'sheet' : `modal ${wide ? 'max-w-2xl' : 'max-w-lg'}`}
    >
      {open && (
        <div className={side ? 'flex h-full flex-col' : 'p-6'}>
          {!side && (
            <div className="mb-4 flex items-start justify-between gap-4">
              <h2 className="text-xl font-bold">{title}</h2>
              <button className="icon-btn" aria-label="Fechar" onClick={onClose}>
                <X className="size-5" aria-hidden />
              </button>
            </div>
          )}
          {children}
        </div>
      )}
    </dialog>
  )
}

export function Stat({ value, label, tone }: { value: ReactNode; label: string; tone?: 'danger' | 'ipe' }) {
  return (
    <div className="min-w-0">
      <p
        className={`font-display text-3xl font-bold tabular-nums ${tone === 'danger' ? 'text-danger' : tone === 'ipe' ? 'text-ipe-ink' : ''}`}
      >
        {value}
      </p>
      <p className="text-sm text-ink-soft">{label}</p>
    </div>
  )
}
