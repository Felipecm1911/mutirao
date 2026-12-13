import { useInfiniteQuery } from '@tanstack/react-query'
import { Avatar, Empty, ErrorState, Loading } from '@/components/ui'
import { useProjectContext } from '@/features/projects/ProjectLayout'
import { api, path, qs } from '@/lib/api'
import { describeEvent, timeAgo } from '@/lib/format'
import type { HistoryEvent } from '@/lib/types'

const PAGE = 30

/** Linha do tempo do projeto inteiro, 30 eventos por vez. O histórico é só de leitura: ninguém edita o passado. */
export function ActivityPage() {
  const { project, openTask } = useProjectContext()
  const events = useInfiniteQuery({
    queryKey: ['project', project.id, 'activity', 'all'],
    queryFn: ({ pageParam }) => api<HistoryEvent[]>(path`/projects/${project.id}/activity` + qs({ before: pageParam })),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.length === PAGE ? last[last.length - 1].id : undefined),
  })

  if (events.isPending) return <Loading />
  if (events.isError) return <ErrorState error={events.error} onRetry={() => events.refetch()} />
  const all = events.data.pages.flat()
  if (all.length === 0) return <Empty>Nada aconteceu neste projeto ainda.</Empty>

  return (
    <div className="max-w-3xl">
      <ol className="space-y-4">
        {all.map((e) => (
          <li key={e.id} className="flex gap-3">
            <Avatar id={e.actorId} name={e.actorName} />
            <div className="min-w-0">
              <p>
                <span className="font-semibold">{e.actorName}</span> {describeEvent(e, false)}{' '}
                {e.taskId && e.type !== 'DELETED' ? (
                  <button className="font-semibold text-mata hover:underline" onClick={() => openTask(e.taskId!)}>
                    {e.taskRef}
                  </button>
                ) : (
                  <span className="font-semibold">{e.taskRef}</span>
                )}
              </p>
              {e.type === 'COMMENTED' && e.changes[0]?.to && (
                <p className="mt-1 border-s-2 border-line ps-3 text-sm text-ink-soft">{e.changes[0].to}</p>
              )}
              <p className="text-xs text-ink-soft">{timeAgo(e.at)}</p>
            </div>
          </li>
        ))}
      </ol>
      {events.hasNextPage && (
        <button className="btn-ghost mt-6" disabled={events.isFetchingNextPage} onClick={() => events.fetchNextPage()}>
          {events.isFetchingNextPage ? 'Carregando…' : 'Carregar mais'}
        </button>
      )}
    </div>
  )
}
