import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, useSyncExternalStore } from 'react'
import { meKey } from './queries'

type Message = {
  type: 'project' | 'task' | 'comment' | 'notification'
  projectId?: string
  taskId?: string | null
  actorId?: string
}

// cartões que outra pessoa acabou de mexer: o quadro dá um destaque rápido neles
const HIGHLIGHT_MS = 2500
// id → quantos destaques estão ativos (mexer duas vezes seguidas não apaga o segundo destaque antes da hora)
const touched = new Map<string, number>()
const listeners = new Set<() => void>()
let version = 0

function notify() {
  version++
  listeners.forEach((l) => l())
}

function markTouched(taskId: string) {
  touched.set(taskId, (touched.get(taskId) ?? 0) + 1)
  notify()
  setTimeout(() => {
    const n = (touched.get(taskId) ?? 1) - 1
    if (n > 0) touched.set(taskId, n)
    else touched.delete(taskId)
    notify()
  }, HIGHLIGHT_MS)
}

/** true por alguns segundos depois que outra pessoa mexeu na tarefa. */
export function useTouchedByOthers(taskId: string): boolean {
  useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => version,
  )
  return touched.has(taskId)
}

export type Connection = 'connecting' | 'online' | 'offline'

/**
 * Uma conexão WebSocket por aba. O servidor só avisa "o projeto X mudou"; aqui isso vira recarga das consultas
 * afetadas (os dados sempre vêm da API, com as permissões de sempre). Cai? Reconecta com espera crescente e,
 * ao voltar, recarrega tudo (pode ter perdido avisos).
 */
export function useRealtime(meId: string | undefined): Connection {
  const qc = useQueryClient()
  const [state, setState] = useState<Connection>('connecting')

  useEffect(() => {
    if (!meId) return
    let ws: WebSocket | null = null
    let retry = 0
    let timer: ReturnType<typeof setTimeout> | undefined
    let stopped = false

    const connect = () => {
      setState('connecting')
      ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`)
      ws.onopen = () => {
        if (retry > 0) void qc.invalidateQueries()
        retry = 0
        setState('online')
      }
      ws.onmessage = (ev) => {
        let msg: Message
        try {
          msg = JSON.parse(ev.data as string) as Message
        } catch {
          return
        }
        if (msg.type === 'notification') {
          void qc.invalidateQueries({ queryKey: ['notifications'] })
          return
        }
        if (!msg.projectId) return
        void qc.invalidateQueries({ queryKey: ['project', msg.projectId] })
        void qc.invalidateQueries({ queryKey: ['org'] })
        if (msg.taskId) {
          void qc.invalidateQueries({ queryKey: ['task', msg.taskId] })
          if (msg.actorId !== meId && msg.type === 'task') markTouched(msg.taskId)
        }
      }
      ws.onclose = () => {
        if (stopped) return
        setState('offline')
        retry++
        // a partir da 2ª queda seguida, confere a sessão: se expirou, o 401 do /auth/me leva ao login
        // (sem isso a aba ficaria "sem conexão" para sempre, mostrando dados velhos)
        if (retry >= 2) void qc.invalidateQueries({ queryKey: meKey })
        timer = setTimeout(connect, Math.min(15_000, 1000 * 2 ** Math.min(retry, 4)))
      }
    }
    connect()
    return () => {
      stopped = true
      clearTimeout(timer)
      ws?.close()
    }
  }, [meId, qc])

  return state
}
