import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { Download, Paperclip, Trash2, X } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { Avatar, ErrorState, Loading, Modal } from '@/components/ui'
import { api, ApiError, path } from '@/lib/api'
import { describeEvent, fileSize, timeAgo } from '@/lib/format'
import { errorMessage, useAction, useAttachments, useComments, useMe, useTask, useTaskHistory, useTasks } from '@/lib/queries'
import type { Project, TaskDetail } from '@/lib/types'
import { TaskFields } from './TaskFields'
import { fromTask, taskSchema, toBody, type TaskForm } from './taskSchema'

const ACCEPT = '.png,.jpg,.jpeg,.gif,.webp,.pdf,.zip,.docx,.xlsx,.pptx,.txt,.csv,.md'
const MAX_BYTES = 10 * 1024 * 1024

function Editor({ project, task, canEdit }: { project: Project; task: TaskDetail; canEdit: boolean }) {
  const qc = useQueryClient()
  const form = useForm<TaskForm>({ resolver: zodResolver(taskSchema), defaultValues: fromTask(task) })
  const [conflict, setConflict] = useState(false)
  // versão sobre a qual a edição começou: a atualização em tempo real troca `task`, mas não pode trocar esta
  // (senão o Salvar passaria por cima do que a outra pessoa gravou, sem aviso)
  const base = useRef(task.version)
  const reset = (t: TaskDetail) => {
    base.current = t.version
    form.reset(fromTask(t))
  }
  const save = useAction(
    (v: TaskForm) => api<TaskDetail>(path`/tasks/${task.id}`, { method: 'PUT', body: toBody(v, base.current) }),
    {
      invalidate: [
        ['project', project.id],
        ['task', task.id],
      ],
      silent: true,
    },
  )

  // outra pessoa salvou e eu não mexi em nada: mostro a versão nova sem perguntar
  useEffect(() => {
    if (!form.formState.isDirty) {
      base.current = task.version
      form.reset(fromTask(task))
    }
  }, [task, form])

  return (
    <form
      noValidate
      onSubmit={form.handleSubmit((v) =>
        save.mutate(v, {
          onSuccess: (saved) => {
            reset(saved)
            setConflict(false)
            toast.success('Tarefa salva')
          },
          onError: (e) => {
            if (e instanceof ApiError && e.status === 409) setConflict(true)
            else toast.error(errorMessage(e))
          },
        }),
      )}
    >
      {conflict && (
        <div role="alert" className="mb-4 rounded-md border border-ipe bg-ipe-soft p-3 text-sm text-ipe-ink">
          <p className="font-semibold">Outra pessoa alterou esta tarefa enquanto você editava.</p>
          <p className="mt-1">Suas mudanças ainda estão no formulário. Veja a versão atual e refaça o que faltar.</p>
          <button
            type="button"
            className="btn-ghost mt-2"
            onClick={async () => {
              const fresh = await qc.fetchQuery({
                queryKey: ['task', task.id],
                queryFn: () => api<TaskDetail>(path`/tasks/${task.id}`),
              })
              reset(fresh)
              setConflict(false)
            }}
          >
            Ver a versão atual
          </button>
        </div>
      )}
      <TaskFields form={form} project={project} readOnly={!canEdit} idPrefix="t" />
      {canEdit && (
        <div className="sticky bottom-0 -mx-5 mt-4 flex items-center justify-end gap-2 border-t border-line bg-surface px-5 py-3">
          {form.formState.isDirty && <span className="me-auto text-sm text-ink-soft">Alterações não salvas</span>}
          <button type="button" className="btn-ghost" disabled={!form.formState.isDirty} onClick={() => reset(task)}>
            Descartar
          </button>
          <button className="btn-primary" disabled={!form.formState.isDirty || save.isPending}>
            {save.isPending ? 'Salvando…' : 'Salvar'}
          </button>
        </div>
      )}
    </form>
  )
}

function Comments({ project, task }: { project: Project; task: TaskDetail }) {
  const me = useMe()
  const comments = useComments(task.id)
  const [body, setBody] = useState('')
  const keys = [
    ['task', task.id],
    ['project', project.id],
  ]
  const send = useAction((b: string) => api(path`/tasks/${task.id}/comments`, { method: 'POST', body: { body: b } }), {
    invalidate: keys,
  })
  const remove = useAction((id: string) => api<void>(path`/comments/${id}`, { method: 'DELETE' }), { invalidate: keys })
  const canComment = !project.archived

  return (
    <section aria-labelledby="comentarios">
      <h3 id="comentarios" className="mb-3 font-bold">
        Comentários {comments.data?.length ? <span className="text-ink-soft">({comments.data.length})</span> : null}
      </h3>
      {comments.isPending ? (
        <Loading />
      ) : (
        <ol className="space-y-4">
          {comments.data?.map((c) => (
            <li key={c.id} className="flex gap-3">
              <Avatar id={c.authorId} name={c.authorName} />
              <div className="min-w-0 flex-1">
                <p className="text-sm">
                  <span className="font-semibold">{c.authorName}</span>{' '}
                  <span className="text-ink-soft">
                    {timeAgo(c.createdAt)}
                    {c.editedAt && ' (editado)'}
                  </span>
                </p>
                <p className="mt-0.5 break-words whitespace-pre-wrap">{c.body}</p>
              </div>
              {(c.authorId === me.data?.id || project.role === 'MANAGER') && canComment && (
                <button
                  className="icon-btn"
                  aria-label={`Apagar comentário de ${c.authorName}`}
                  onClick={() => {
                    if (confirm('Apagar este comentário?')) remove.mutate(c.id)
                  }}
                >
                  <Trash2 className="size-4" aria-hidden />
                </button>
              )}
            </li>
          ))}
        </ol>
      )}
      {canComment && (
        <form
          className="mt-4"
          onSubmit={(e) => {
            e.preventDefault()
            if (body.trim()) send.mutate(body, { onSuccess: () => setBody('') })
          }}
        >
          <label htmlFor="novo-comentario" className="sr-only">
            Escrever comentário
          </label>
          <textarea
            id="novo-comentario"
            rows={3}
            maxLength={5000}
            className="field"
            placeholder="Escreva um comentário. Use @Nome para avisar alguém do projeto."
            value={body}
            onChange={(e) => setBody(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) e.currentTarget.form?.requestSubmit()
            }}
          />
          <div className="mt-2 flex justify-end">
            <button className="btn-primary" disabled={!body.trim() || send.isPending}>
              {send.isPending ? 'Enviando…' : 'Comentar'}
            </button>
          </div>
        </form>
      )}
    </section>
  )
}

function Attachments({ project, task, canEdit }: { project: Project; task: TaskDetail; canEdit: boolean }) {
  const me = useMe()
  const files = useAttachments(task.id)
  const input = useRef<HTMLInputElement>(null)
  const keys = [
    ['task', task.id],
    ['project', project.id],
  ]
  const upload = useAction(
    (file: File) => {
      const form = new FormData()
      form.append('file', file)
      return api(path`/tasks/${task.id}/attachments`, { method: 'POST', form })
    },
    { invalidate: keys, success: 'Arquivo anexado' },
  )
  const remove = useAction((id: string) => api<void>(path`/attachments/${id}`, { method: 'DELETE' }), { invalidate: keys })

  return (
    <section aria-labelledby="anexos">
      <div className="mb-3 flex items-center justify-between gap-2">
        <h3 id="anexos" className="font-bold">
          Anexos {files.data?.length ? <span className="text-ink-soft">({files.data.length})</span> : null}
        </h3>
        {canEdit && (
          <>
            <input
              ref={input}
              type="file"
              accept={ACCEPT}
              className="sr-only"
              tabIndex={-1}
              aria-label="Escolher arquivo para anexar"
              onChange={(e) => {
                const f = e.target.files?.[0]
                e.target.value = ''
                if (!f) return
                if (f.size > MAX_BYTES) toast.error('Envie arquivos de até 10 MB.')
                else upload.mutate(f)
              }}
            />
            <button className="btn-ghost" disabled={upload.isPending} onClick={() => input.current?.click()}>
              <Paperclip className="size-4" aria-hidden /> {upload.isPending ? 'Enviando…' : 'Anexar arquivo'}
            </button>
          </>
        )}
      </div>
      {files.data?.length ? (
        <ul className="divide-y divide-line rounded-md border border-line">
          {files.data.map((f) => (
            <li key={f.id} className="flex items-center gap-3 px-3 py-2">
              <div className="min-w-0 flex-1">
                <p className="truncate font-medium">{f.filename}</p>
                <p className="text-xs text-ink-soft">
                  {fileSize(f.size)}, por {f.uploaderName}, {timeAgo(f.createdAt)}
                </p>
              </div>
              <a className="icon-btn" href={`/api/attachments/${f.id}`} download aria-label={`Baixar ${f.filename}`}>
                <Download className="size-4" aria-hidden />
              </a>
              {canEdit && (f.uploaderId === me.data?.id || project.role === 'MANAGER') && (
                <button
                  className="icon-btn"
                  aria-label={`Remover ${f.filename}`}
                  onClick={() => {
                    if (confirm(`Remover ${f.filename}?`)) remove.mutate(f.id)
                  }}
                >
                  <Trash2 className="size-4" aria-hidden />
                </button>
              )}
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-sm text-ink-soft">Nenhum arquivo. Imagens, PDF, documentos do Office, ZIP e texto, até 10 MB.</p>
      )}
    </section>
  )
}

function HistoryList({ task }: { task: TaskDetail }) {
  const history = useTaskHistory(task.id)
  return (
    <section aria-labelledby="historico">
      <h3 id="historico" className="mb-3 font-bold">
        Histórico
      </h3>
      {history.isPending ? (
        <Loading />
      ) : (
        <ol className="space-y-2 border-s-2 border-line ps-4 text-sm">
          {history.data?.map((e) => (
            <li key={e.id}>
              <span className="font-semibold">{e.actorName}</span> {describeEvent(e, false)}{' '}
              <span className="text-ink-soft">{timeAgo(e.at)}</span>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}

export function TaskDrawer({ project, taskId, onClose }: { project: Project; taskId: string | null; onClose: () => void }) {
  const task = useTask(taskId ?? undefined)
  const all = useTasks(project.id, { status: 'board' })
  const canEdit = project.role !== 'VIEWER' && !project.archived
  const keys = [
    ['project', project.id],
    ['task', taskId],
  ]
  const move = useAction(
    (columnId: string) => {
      const others = (all.data ?? []).filter((t) => t.columnId === columnId && t.id !== taskId)
      const after = others.sort((a, b) => a.position - b.position).at(-1)?.id ?? null
      return api(path`/tasks/${taskId ?? ''}/move`, {
        method: 'POST',
        body: { columnId, afterTaskId: after, version: task.data?.version },
      })
    },
    { invalidate: keys },
  )
  const remove = useAction(() => api<void>(path`/tasks/${taskId ?? ''}`, { method: 'DELETE' }), {
    invalidate: [['project', project.id]],
    success: 'Tarefa apagada',
  })

  return (
    <Modal open={!!taskId} onClose={onClose} title={task.data ? `${task.data.ref}: ${task.data.title}` : 'Tarefa'} side>
      <div className="flex items-center gap-3 border-b border-line px-5 py-3">
        <span className="text-sm font-bold text-mata">{task.data?.ref}</span>
        {task.data && (
          <>
            <label htmlFor="mover-coluna" className="sr-only">
              Coluna
            </label>
            <select
              id="mover-coluna"
              className="field w-auto py-1 text-sm"
              value={task.data.columnId}
              disabled={!canEdit || move.isPending}
              onChange={(e) => move.mutate(e.target.value)}
            >
              {project.columns.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </>
        )}
        <span className="ms-auto flex items-center gap-1">
          {project.role === 'MANAGER' && canEdit && task.data && (
            <button
              className="icon-btn"
              aria-label="Apagar tarefa"
              onClick={() => {
                if (confirm(`Apagar ${task.data?.ref}? Comentários e anexos vão junto; o histórico fica registrado.`))
                  remove.mutate(undefined, { onSuccess: onClose })
              }}
            >
              <Trash2 className="size-5" aria-hidden />
            </button>
          )}
          <button className="icon-btn" aria-label="Fechar" onClick={onClose}>
            <X className="size-5" aria-hidden />
          </button>
        </span>
      </div>
      <div className="flex-1 overflow-y-auto px-5 py-5">
        {task.isPending ? (
          <Loading />
        ) : task.isError ? (
          <ErrorState error={task.error} />
        ) : (
          <div className="space-y-8">
            <h2 className="sr-only">{task.data.title}</h2>
            <p className="text-xs text-ink-soft">
              Criada por {task.data.createdBy} {timeAgo(task.data.createdAt)}
              {task.data.completedAt && `, concluída ${timeAgo(task.data.completedAt)}`}
            </p>
            <Editor key={task.data.id} project={project} task={task.data} canEdit={canEdit} />
            <Attachments project={project} task={task.data} canEdit={canEdit} />
            <Comments project={project} task={task.data} />
            <HistoryList task={task.data} />
          </div>
        )}
      </div>
    </Modal>
  )
}
