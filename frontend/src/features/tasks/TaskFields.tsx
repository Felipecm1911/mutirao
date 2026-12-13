import { Controller, type UseFormReturn } from 'react-hook-form'
import { Avatar, FieldError, LabelChip } from '@/components/ui'
import { priorities, priorityLabel } from '@/lib/format'
import type { Project } from '@/lib/types'
import type { TaskForm } from './taskSchema'

/** Lista de opções marcáveis (responsáveis, etiquetas) como checkboxes de verdade. */
function Picker<T extends { id: string }>({
  legend,
  items,
  value,
  onChange,
  render,
  disabled,
}: {
  legend: string
  items: T[]
  value: string[]
  onChange: (v: string[]) => void
  render: (item: T) => React.ReactNode
  disabled?: boolean
}) {
  return (
    <fieldset disabled={disabled}>
      <legend className="label">{legend}</legend>
      {items.length === 0 ? (
        <p className="text-sm text-ink-soft">Nenhuma opção neste projeto.</p>
      ) : (
        <div className="flex flex-wrap gap-1.5">
          {items.map((item) => {
            const checked = value.includes(item.id)
            return (
              <label
                key={item.id}
                className={`flex cursor-pointer items-center gap-2 rounded-md border px-2 py-1.5 text-sm has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-mata ${
                  checked ? 'border-mata bg-mata-soft' : 'border-line bg-surface hover:bg-sunken'
                }`}
              >
                <input
                  type="checkbox"
                  className="sr-only"
                  checked={checked}
                  onChange={() => onChange(checked ? value.filter((v) => v !== item.id) : [...value, item.id])}
                />
                {render(item)}
              </label>
            )
          })}
        </div>
      )}
    </fieldset>
  )
}

export function TaskFields({
  form,
  project,
  readOnly = false,
  idPrefix,
}: {
  form: UseFormReturn<TaskForm>
  project: Project
  readOnly?: boolean
  idPrefix: string
}) {
  const { errors } = form.formState
  const id = (s: string) => `${idPrefix}-${s}`
  return (
    <div className="space-y-4">
      <div>
        <label htmlFor={id('title')} className="label">
          Título
        </label>
        <input
          id={id('title')}
          className="field text-base font-semibold"
          readOnly={readOnly}
          aria-invalid={!!errors.title}
          aria-describedby={errors.title ? id('title-erro') : undefined}
          {...form.register('title')}
        />
        <FieldError id={id('title-erro')} message={errors.title?.message} />
      </div>
      <div>
        <label htmlFor={id('desc')} className="label">
          Descrição
        </label>
        <textarea
          id={id('desc')}
          rows={5}
          className="field"
          readOnly={readOnly}
          placeholder={readOnly ? '' : 'Contexto, critérios de pronto, links…'}
          aria-invalid={!!errors.description}
          {...form.register('description')}
        />
        <FieldError id={id('desc-erro')} message={errors.description?.message} />
      </div>
      <div className="grid gap-4 sm:grid-cols-3">
        <div>
          <label htmlFor={id('prio')} className="label">
            Prioridade
          </label>
          <select id={id('prio')} className="field" disabled={readOnly} {...form.register('priority')}>
            {priorities.map((p) => (
              <option key={p} value={p}>
                {priorityLabel[p]}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor={id('start')} className="label">
            Início
          </label>
          <input id={id('start')} type="date" className="field" readOnly={readOnly} {...form.register('startDate')} />
        </div>
        <div>
          <label htmlFor={id('due')} className="label">
            Prazo
          </label>
          <input
            id={id('due')}
            type="date"
            className="field"
            readOnly={readOnly}
            aria-invalid={!!errors.dueDate}
            aria-describedby={errors.dueDate ? id('due-erro') : undefined}
            {...form.register('dueDate')}
          />
          <FieldError id={id('due-erro')} message={errors.dueDate?.message} />
        </div>
      </div>
      <Controller
        control={form.control}
        name="assigneeIds"
        render={({ field }) => (
          <Picker
            legend="Responsáveis"
            items={project.members.filter((m) => m.role !== 'VIEWER' || field.value.includes(m.id))}
            value={field.value}
            onChange={field.onChange}
            disabled={readOnly}
            render={(m) => (
              <>
                <Avatar id={m.id} name={m.name} size="sm" />
                {m.name}
              </>
            )}
          />
        )}
      />
      <Controller
        control={form.control}
        name="labelIds"
        render={({ field }) => (
          <Picker
            legend="Etiquetas"
            items={project.labels}
            value={field.value}
            onChange={field.onChange}
            disabled={readOnly}
            render={(l) => <LabelChip label={l} />}
          />
        )}
      />
    </div>
  )
}
