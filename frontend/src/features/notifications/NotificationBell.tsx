import { Bell } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { Empty, Loading, Modal } from '@/components/ui'
import { api } from '@/lib/api'
import { timeAgo } from '@/lib/format'
import { useAction, useNotifications, useUnread } from '@/lib/queries'
import type { Notification } from '@/lib/types'

export function NotificationBell() {
  const [open, setOpen] = useState(false)
  const unread = useUnread()
  const list = useNotifications(open)
  const navigate = useNavigate()
  const readOne = useAction((id: number) => api<void>(`/notifications/${id}/read`, { method: 'POST' }), {
    invalidate: [['notifications']],
  })
  const readAll = useAction(() => api<void>('/notifications/read', { method: 'POST' }), { invalidate: [['notifications']] })
  const count = unread.data?.count ?? 0

  const go = (n: Notification) => {
    if (!n.read) readOne.mutate(n.id)
    setOpen(false)
    if (n.projectId) navigate(`/p/${n.projectId}${n.taskId ? `?tarefa=${n.taskId}` : ''}`)
  }

  return (
    <>
      <button
        className="icon-btn relative"
        aria-label={count ? `Notificações, ${count} não lidas` : 'Notificações'}
        onClick={() => setOpen(true)}
      >
        <Bell className="size-5" aria-hidden />
        {count > 0 && (
          <span className="absolute -top-0.5 -right-0.5 grid h-4 min-w-4 place-items-center rounded-full bg-ipe px-1 text-[0.65rem] font-bold text-ink tabular-nums">
            {count > 9 ? '9+' : count}
          </span>
        )}
      </button>
      <Modal open={open} onClose={() => setOpen(false)} title="Notificações">
        {list.isPending ? (
          <Loading />
        ) : !list.data?.length ? (
          <Empty>Nada por aqui. Você recebe avisos quando for atribuído, mencionado ou quando comentarem nas suas tarefas.</Empty>
        ) : (
          <>
            {count > 0 && (
              <button className="btn-ghost mb-3" onClick={() => readAll.mutate(undefined)}>
                Marcar todas como lidas
              </button>
            )}
            <ul className="-mx-2 max-h-[60vh] space-y-0.5 overflow-y-auto">
              {list.data.map((n) => (
                <li key={n.id}>
                  <button className="flex w-full gap-3 rounded-md px-2 py-2.5 text-start hover:bg-sunken" onClick={() => go(n)}>
                    <span className={`mt-1.5 size-2 shrink-0 rounded-full ${n.read ? 'bg-transparent' : 'bg-ipe'}`} aria-hidden />
                    <span className="min-w-0">
                      <span className={`block ${n.read ? 'text-ink-soft' : ''}`}>
                        {!n.read && <span className="sr-only">Não lida: </span>}
                        {n.text}
                      </span>
                      <span className="text-xs text-ink-soft">{timeAgo(n.at)}</span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </>
        )}
      </Modal>
    </>
  )
}
