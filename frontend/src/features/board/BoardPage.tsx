import {
  closestCorners,
  DndContext,
  DragOverlay,
  KeyboardSensor,
  MouseSensor,
  TouchSensor,
  useDroppable,
  useSensor,
  useSensors,
  type Announcements,
  type DragEndEvent,
  type DragOverEvent,
  type DragStartEvent,
} from '@dnd-kit/core'
import { SortableContext, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from '@dnd-kit/sortable'
import { CSS } from '@dnd-kit/utilities'
import { useQueryClient } from '@tanstack/react-query'
import { GripVertical, MessageSquare, Paperclip, Plus } from 'lucide-react'
import { useMemo, useState } from 'react'
import { toast } from 'sonner'
import { AvatarStack, DueChip, ErrorState, LabelChip, Loading, PriorityMark } from '@/components/ui'
import { Filters, useProjectContext } from '@/features/projects/ProjectLayout'
import { api, ApiError, path } from '@/lib/api'
import { laneOf, moveCard, overWip, toLanes, type Lanes } from '@/lib/board'
import { errorMessage, tasksKey, useAction, useTasks } from '@/lib/queries'
import { useTouchedByOthers } from '@/lib/realtime'
import type { Column, Project, TaskSummary } from '@/lib/types'

const COL = 'col:'

function CardBody({ task, project }: { task: TaskSummary; project: Project }) {
  const people = project.members.filter((m) => task.assigneeIds.includes(m.id))
  const labels = project.labels.filter((l) => task.labelIds.includes(l.id))
  return (
    <>
      <div className="flex items-center gap-2">
        <span className="text-xs font-bold text-mata">{task.ref}</span>
        <PriorityMark value={task.priority} />
      </div>
      <p className="mt-1 leading-snug font-semibold break-words">{task.title}</p>
      {labels.length > 0 && (
        <div className="mt-2 flex flex-wrap gap-1">
          {labels.map((l) => (
            <LabelChip key={l.id} label={l} />
          ))}
        </div>
      )}
      <div className="mt-2.5 flex items-center gap-2 text-xs text-ink-soft">
        {task.dueDate && <DueChip dueDate={task.dueDate} completed={!!task.completedAt} />}
        {task.commentCount > 0 && (
          <span className="flex items-center gap-0.5" title={`${task.commentCount} comentários`}>
            <MessageSquare className="size-3.5" aria-hidden />
            {task.commentCount}
            <span className="sr-only">comentários</span>
          </span>
        )}
        {task.attachmentCount > 0 && (
          <span className="flex items-center gap-0.5" title={`${task.attachmentCount} anexos`}>
            <Paperclip className="size-3.5" aria-hidden />
            {task.attachmentCount}
            <span className="sr-only">anexos</span>
          </span>
        )}
        <span className="ms-auto">
          <AvatarStack people={people} />
        </span>
      </div>
    </>
  )
}

function Card({ task, project, canDrag, onOpen }: { task: TaskSummary; project: Project; canDrag: boolean; onOpen: () => void }) {
  const touched = useTouchedByOthers(task.id)
  const { setNodeRef, setActivatorNodeRef, attributes, listeners, transform, transition, isDragging } = useSortable({
    id: task.id,
    disabled: !canDrag,
  })
  // mouse e toque arrastam pelo cartão inteiro; o teclado só pela alça (Enter no título abre a tarefa)
  const { onKeyDown, ...pointer } = (listeners ?? {}) as Record<string, (e: unknown) => void>
  return (
    <li
      ref={setNodeRef}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      {...pointer}
      className={`group relative rounded-md border border-line bg-surface p-3 shadow-[0_1px_0_var(--line)] ${
        isDragging ? 'opacity-40' : ''
      } ${touched ? 'touched' : ''} ${canDrag ? 'cursor-grab active:cursor-grabbing' : ''} touch-manipulation`}
      data-task={task.ref}
    >
      <button className="absolute inset-0 rounded-md" aria-label={`Abrir ${task.ref}: ${task.title}`} onClick={onOpen} />
      <div className="pointer-events-none relative pe-5">
        <CardBody task={task} project={project} />
      </div>
      {canDrag && (
        <button
          ref={setActivatorNodeRef}
          {...attributes}
          onKeyDown={onKeyDown}
          aria-label={`Mover ${task.ref}`}
          aria-roledescription="cartão arrastável"
          className="absolute top-2 right-1 grid size-7 place-items-center rounded text-ink-soft opacity-60 group-hover:opacity-100 hover:bg-sunken focus-visible:opacity-100"
        >
          <GripVertical className="size-4" aria-hidden />
        </button>
      )}
    </li>
  )
}

function Lane({
  column,
  tasks,
  project,
  canWrite,
  onOpen,
  onAdd,
}: {
  column: Column
  tasks: TaskSummary[]
  project: Project
  canWrite: boolean
  onOpen: (id: string) => void
  onAdd: () => void
}) {
  const { setNodeRef, isOver } = useDroppable({ id: COL + column.id })
  const over = overWip(column, tasks.length)
  return (
    <section
      aria-labelledby={`lane-${column.id}`}
      className={`flex w-[18rem] shrink-0 flex-col rounded-lg bg-sunken/60 ${isOver ? 'ring-2 ring-mata/40' : ''}`}
    >
      <header className="flex items-baseline gap-2 px-3 pt-3 pb-2">
        <h2 id={`lane-${column.id}`} className="font-bold">
          {column.name}
        </h2>
        <span className={`text-sm tabular-nums ${over ? 'font-bold text-danger' : 'text-ink-soft'}`}>
          {tasks.length}
          {column.wipLimit !== null && `/${column.wipLimit}`}
          {over && <span className="sr-only"> (acima do limite de {column.wipLimit})</span>}
        </span>
      </header>
      {column.category === 'DONE' && (
        <p className="mx-3 -mt-1 mb-2 text-xs text-ink-soft">Concluídas nos últimos 14 dias. As mais antigas ficam na Lista.</p>
      )}
      {over && (
        <p className="mx-3 mb-2 rounded-sm bg-danger-soft px-2 py-1 text-xs text-danger">
          Acima do limite: termine algo antes de puxar mais.
        </p>
      )}
      <SortableContext id={column.id} items={tasks.map((t) => t.id)} strategy={verticalListSortingStrategy}>
        <ul ref={setNodeRef} className="flex min-h-24 flex-1 flex-col gap-2 px-2 pb-2">
          {tasks.map((t) => (
            <Card key={t.id} task={t} project={project} canDrag={canWrite} onOpen={() => onOpen(t.id)} />
          ))}
        </ul>
      </SortableContext>
      {canWrite && (
        <button
          className="mx-2 mb-2 flex items-center gap-1.5 rounded-md px-2 py-1.5 text-sm text-ink-soft hover:bg-surface hover:text-ink"
          onClick={onAdd}
        >
          <Plus className="size-4" aria-hidden /> Adicionar em {column.name}
        </button>
      )}
    </section>
  )
}

export function BoardPage() {
  const { project, filters, openTask, newTask } = useProjectContext()
  // o quadro traz as abertas e só as concluídas recentes (o servidor corta; a Lista mostra todas)
  const boardFilters = { ...filters, status: 'board' }
  const tasks = useTasks(project.id, boardFilters)
  const serverLanes = useMemo(() => toLanes(project.columns, tasks.data ?? []), [project.columns, tasks.data])
  // estado local só durante o arraste e até o servidor responder; depois volta a valer o que veio da API
  const [local, setLocal] = useState<Lanes | null>(null)
  const [activeId, setActiveId] = useState<string | null>(null)
  const lanes = local ?? serverLanes
  const canWrite = project.role !== 'VIEWER' && !project.archived
  const all = Object.values(lanes).flat()
  const refOf = (id: string | number) => all.find((t) => t.id === id)?.ref ?? 'cartão'
  const columnName = (id: string) => project.columns.find((c) => c.id === id)?.name ?? ''

  const move = useAction(
    (v: { taskId: string; columnId: string; afterTaskId: string | null; version: number }) =>
      api(path`/tasks/${v.taskId}/move`, {
        method: 'POST',
        body: { columnId: v.columnId, afterTaskId: v.afterTaskId, version: v.version },
      }),
    { invalidate: [['project', project.id], ['org']], silent: true },
  )

  const sensors = useSensors(
    useSensor(MouseSensor, { activationConstraint: { distance: 6 } }),
    useSensor(TouchSensor, { activationConstraint: { delay: 220, tolerance: 6 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  const target = (id: string | number): string | undefined =>
    String(id).startsWith(COL) ? String(id).slice(COL.length) : laneOf(lanes, String(id))

  const qc = useQueryClient()

  const onDragStart = (e: DragStartEvent) => {
    setActiveId(String(e.active.id))
    setLocal(serverLanes)
  }

  // ao passar sobre outra coluna, o cartão já "entra" nela (a lista abre espaço)
  const onDragOver = ({ active, over }: DragOverEvent) => {
    if (!over || !local) return
    const from = laneOf(local, String(active.id))
    const to = target(over.id)
    if (!from || !to || from === to) return
    const index = String(over.id).startsWith(COL) ? local[to].length : local[to].findIndex((t) => t.id === over.id)
    setLocal(moveCard(local, String(active.id), to, index < 0 ? local[to].length : index).lanes)
  }

  const onDragEnd = ({ active, over }: DragEndEvent) => {
    setActiveId(null)
    const id = String(active.id)
    const original = serverLanes
    const fromServer = all.find((t) => t.id === id)
    if (!over || !local || !fromServer) return setLocal(null)
    const to = target(over.id)!
    // soltar sobre um cartão = ocupar o lugar dele (como arrayMove); sobre a coluna vazia = ir para o fim
    const overIndex = String(over.id).startsWith(COL) ? local[to].length : local[to].findIndex((t) => t.id === over.id)
    const result = moveCard(local, id, to, overIndex < 0 ? local[to].length : overIndex)
    setLocal(null)
    const before = laneOf(original, id)
    const beforeIndex = before ? original[before].findIndex((t) => t.id === id) : -1
    const newIndex = result.lanes[to].findIndex((t) => t.id === id)
    if (before === to && newIndex === beforeIndex) return

    // otimista no próprio cache: um segundo arraste logo em seguida já parte do quadro novo
    const prev = result.lanes[to][newIndex - 1]?.position
    const next = result.lanes[to][newIndex + 1]?.position
    const position =
      prev === undefined ? (next === undefined ? 1024 : next - 1) : next === undefined ? prev + 1024 : (prev + next) / 2
    const key = tasksKey(project.id, boardFilters)
    void qc.cancelQueries({ queryKey: key })
    qc.setQueryData<TaskSummary[]>(key, (old) =>
      old?.map((t) => (t.id === id ? { ...t, columnId: to, position, version: t.version + 1 } : t)),
    )
    move.mutate(
      { taskId: id, columnId: to, afterTaskId: result.afterTaskId, version: fromServer.version },
      {
        onError: (err) => {
          toast.error(
            err instanceof ApiError && err.status === 409
              ? 'O quadro mudou enquanto você arrastava. Ele foi atualizado.'
              : errorMessage(err),
          )
        },
      },
    )
  }

  const announcements: Announcements = {
    onDragStart: ({ active }) => `Pegou ${refOf(active.id)}. Use as setas para mover e Espaço para soltar; Esc cancela.`,
    onDragOver: ({ active, over }) =>
      over ? `${refOf(active.id)} sobre a coluna ${columnName(target(over.id) ?? '')}.` : `${refOf(active.id)} fora das colunas.`,
    onDragEnd: ({ active, over }) =>
      over ? `${refOf(active.id)} solto em ${columnName(target(over.id) ?? '')}.` : `${refOf(active.id)} voltou ao lugar.`,
    onDragCancel: ({ active }) => `Movimento de ${refOf(active.id)} cancelado.`,
  }

  if (tasks.isPending) return <Loading />
  if (tasks.isError) return <ErrorState error={tasks.error} onRetry={() => tasks.refetch()} />
  const activeTask = activeId ? all.find((t) => t.id === activeId) : undefined

  return (
    <div>
      <div className="mb-4">
        <Filters project={project} />
      </div>
      <DndContext
        sensors={sensors}
        collisionDetection={closestCorners}
        onDragStart={onDragStart}
        onDragOver={onDragOver}
        onDragEnd={onDragEnd}
        onDragCancel={() => {
          setActiveId(null)
          setLocal(null)
        }}
        accessibility={{
          announcements,
          screenReaderInstructions: {
            draggable:
              'Para mover um cartão, pressione Espaço na alça. Use as setas para escolher o lugar e Espaço de novo para soltar. Esc cancela.',
          },
        }}
      >
        <div className="-mx-4 flex gap-3 overflow-x-auto px-4 pb-4 sm:-mx-6 sm:px-6 lg:-mx-8 lg:px-8">
          {project.columns.map((c) => (
            <Lane
              key={c.id}
              column={c}
              tasks={lanes[c.id] ?? []}
              project={project}
              canWrite={canWrite}
              onOpen={openTask}
              onAdd={() => newTask(c.id)}
            />
          ))}
        </div>
        <DragOverlay>
          {activeTask && (
            <div className="w-[17rem] rotate-1 rounded-md border border-mata bg-surface p-3 shadow-lg">
              <CardBody task={activeTask} project={project} />
            </div>
          )}
        </DragOverlay>
      </DndContext>
    </div>
  )
}
