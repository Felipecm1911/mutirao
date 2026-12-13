import { useMutation, useQuery, useQueryClient, type QueryKey } from '@tanstack/react-query'
import { useSyncExternalStore } from 'react'
import { toast } from 'sonner'
import { api, ApiError, path, qs } from './api'
import type {
  Attachment,
  Comment,
  HistoryEvent,
  Invite,
  Me,
  Notification,
  OrgDetail,
  OrgSummary,
  Project,
  ProjectSummary,
  Report,
  TaskDetail,
  TaskFilters,
  TaskSummary,
  Team,
} from './types'

export const meKey = ['auth', 'me'] as const

/** Usuário logado; null quando não há sessão (401). */
export function useMe() {
  return useQuery({
    queryKey: meKey,
    queryFn: async () => {
      try {
        return await api<Me>('/auth/me')
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null
        throw e
      }
    },
    staleTime: 5 * 60_000,
  })
}

export function useAuthMutation(kind: 'login' | 'signup') {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: (body: Record<string, string>) => api<Me>(`/auth/${kind}`, { method: 'POST', body }),
    onSuccess: (me) => {
      qc.clear()
      qc.setQueryData(meKey, me)
    },
  })
}

export function useLogout() {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: () => api<void>('/auth/logout', { method: 'POST' }),
    onSettled: () => {
      qc.clear()
      qc.setQueryData(meKey, null)
    },
  })
}

// ===== organização atual (escolhida na sidebar, lembrada neste navegador) =====

const ORG_KEY = 'mutirao-org'
const listeners = new Set<() => void>()
let selectedOrg: string | null = (() => {
  try {
    return localStorage.getItem(ORG_KEY)
  } catch {
    return null
  }
})()

export function selectOrg(id: string) {
  selectedOrg = id
  try {
    localStorage.setItem(ORG_KEY, id)
  } catch {
    /* sem armazenamento: vale só nesta aba */
  }
  listeners.forEach((l) => l())
}

export const useOrgs = () => useQuery({ queryKey: ['orgs'], queryFn: () => api<OrgSummary[]>('/orgs') })

/** Organização em uso: a escolhida, se a pessoa ainda for membro, senão a primeira. */
export function useCurrentOrg(): { org: OrgSummary | undefined; orgs: ReturnType<typeof useOrgs> } {
  const orgs = useOrgs()
  const chosen = useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => selectedOrg,
  )
  const org = orgs.data?.find((o) => o.id === chosen) ?? orgs.data?.[0]
  return { org, orgs }
}

export const useOrg = (id: string | undefined) =>
  useQuery({ queryKey: ['org', id], queryFn: () => api<OrgDetail>(path`/orgs/${id}`), enabled: !!id })

export const useTeams = (orgId: string | undefined) =>
  useQuery({ queryKey: ['org', orgId, 'teams'], queryFn: () => api<Team[]>(path`/orgs/${orgId}/teams`), enabled: !!orgId })

export const useInvites = (orgId: string | undefined, enabled: boolean) =>
  useQuery({
    queryKey: ['org', orgId, 'invites'],
    queryFn: () => api<Invite[]>(path`/orgs/${orgId}/invites`),
    enabled: !!orgId && enabled,
  })

export const useProjects = (orgId: string | undefined) =>
  useQuery({
    queryKey: ['org', orgId, 'projects'],
    queryFn: () => api<ProjectSummary[]>(path`/orgs/${orgId}/projects`),
    enabled: !!orgId,
  })

export const useMyTasks = (orgId: string | undefined) =>
  useQuery({
    queryKey: ['org', orgId, 'my-tasks'],
    queryFn: () => api<TaskSummary[]>(path`/orgs/${orgId}/my-tasks`),
    enabled: !!orgId,
  })

export const useOrgActivity = (orgId: string | undefined) =>
  useQuery({
    queryKey: ['org', orgId, 'activity'],
    queryFn: () => api<HistoryEvent[]>(path`/orgs/${orgId}/activity`),
    enabled: !!orgId,
  })

// ===== projeto =====

export const useProject = (id: string | undefined) =>
  useQuery({ queryKey: ['project', id], queryFn: () => api<Project>(path`/projects/${id}`), enabled: !!id })

export const tasksKey = (projectId: string, filters: TaskFilters = {}) => ['project', projectId, 'tasks', filters] as const

export const useTasks = (projectId: string | undefined, filters: TaskFilters = {}) =>
  useQuery({
    queryKey: tasksKey(projectId ?? '', filters),
    queryFn: () => api<TaskSummary[]>(path`/projects/${projectId}/tasks` + qs(filters)),
    enabled: !!projectId,
  })

export const useProjectActivity = (projectId: string | undefined) =>
  useQuery({
    queryKey: ['project', projectId, 'activity'],
    queryFn: () => api<HistoryEvent[]>(path`/projects/${projectId}/activity`),
    enabled: !!projectId,
  })

export const useReport = (projectId: string | undefined) =>
  useQuery({
    queryKey: ['project', projectId, 'report'],
    queryFn: () => api<Report>(path`/projects/${projectId}/report`),
    enabled: !!projectId,
  })

// ===== tarefa =====

export const useTask = (id: string | undefined) =>
  useQuery({ queryKey: ['task', id], queryFn: () => api<TaskDetail>(path`/tasks/${id}`), enabled: !!id, retry: false })

export const useComments = (id: string | undefined) =>
  useQuery({ queryKey: ['task', id, 'comments'], queryFn: () => api<Comment[]>(path`/tasks/${id}/comments`), enabled: !!id })

export const useAttachments = (id: string | undefined) =>
  useQuery({
    queryKey: ['task', id, 'attachments'],
    queryFn: () => api<Attachment[]>(path`/tasks/${id}/attachments`),
    enabled: !!id,
  })

export const useTaskHistory = (id: string | undefined) =>
  useQuery({ queryKey: ['task', id, 'history'], queryFn: () => api<HistoryEvent[]>(path`/tasks/${id}/history`), enabled: !!id })

// ===== notificações =====

export const useNotifications = (enabled: boolean) =>
  useQuery({ queryKey: ['notifications', 'list'], queryFn: () => api<Notification[]>('/notifications'), enabled })

export const useUnread = () =>
  useQuery({ queryKey: ['notifications', 'unread'], queryFn: () => api<{ count: number }>('/notifications/unread') })

// ===== escrita =====

export function errorMessage(e: unknown): string {
  if (e instanceof ApiError) return Object.values(e.fieldErrors)[0] ?? e.message
  return 'Não foi possível falar com o servidor.'
}

/**
 * Mutação que, ao terminar, recarrega as consultas afetadas (por prefixo de chave) e mostra o erro num aviso.
 * Quem precisa tratar o erro no formulário passa `silent`.
 */
export function useAction<TVars, TResult = unknown>(
  fn: (vars: TVars) => Promise<TResult>,
  opts: { invalidate?: QueryKey[]; success?: string; silent?: boolean } = {},
) {
  const qc = useQueryClient()
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      if (opts.success) toast.success(opts.success)
    },
    onError: (e) => {
      if (!opts.silent) toast.error(errorMessage(e))
    },
    onSettled: () => Promise.all((opts.invalidate ?? [[]]).map((queryKey) => qc.invalidateQueries({ queryKey }))),
  })
}
