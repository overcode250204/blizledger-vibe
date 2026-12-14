import { InputHTMLAttributes, SelectHTMLAttributes, TextareaHTMLAttributes, forwardRef, useId } from 'react'
import { clsx } from '@/lib/utils'

const fieldBase =
  'w-full rounded-md border border-ink-600/20 bg-white px-3 h-10 text-sm text-ink-900 placeholder:text-slate-500 transition-shadow focus:border-ledger-600 focus:outline-none focus:ring-2 focus:ring-ledger-500/15 disabled:cursor-not-allowed disabled:bg-paper-100 disabled:text-slate-500'

function Wrapper({ label, hint, error, required, children, id }: { label?: string; hint?: string; error?: string; required?: boolean; children: React.ReactNode; id: string }) {
  return (
    <div className="w-full">
      {label && (
        <label htmlFor={id} className="mb-1.5 block text-xs font-medium text-ink-700">
          {label}
          {required && <span className="ml-0.5 text-crimson-500">*</span>}
        </label>
      )}
      {children}
      {error ? (
        <p id={`${id}-error`} className="mt-1.5 text-xs text-crimson-600">{error}</p>
      ) : hint ? (
        <p id={`${id}-hint`} className="mt-1.5 text-xs text-slate-600">{hint}</p>
      ) : null}
    </div>
  )
}

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  label?: string
  hint?: string
  error?: string
}
export const Input = forwardRef<HTMLInputElement, InputProps>(({ label, hint, error, className, id, required, ...rest }, ref) => {
  const autoId = useId()
  const fieldId = id ?? autoId
  return (
    <Wrapper label={label} hint={hint} error={error} required={required} id={fieldId}>
      <input ref={ref} id={fieldId} required={required} aria-invalid={error ? true : undefined} aria-describedby={error ? `${fieldId}-error` : hint ? `${fieldId}-hint` : undefined} className={clsx(fieldBase, error && 'border-crimson-500', className)} {...rest} />
    </Wrapper>
  )
})
Input.displayName = 'Input'

interface SelectProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label?: string
  hint?: string
  error?: string
}
export const Select = forwardRef<HTMLSelectElement, SelectProps>(({ label, hint, error, className, id, children, required, ...rest }, ref) => {
  const autoId = useId()
  const fieldId = id ?? autoId
  return (
    <Wrapper label={label} hint={hint} error={error} required={required} id={fieldId}>
      <select ref={ref} id={fieldId} required={required} aria-invalid={error ? true : undefined} aria-describedby={error ? `${fieldId}-error` : hint ? `${fieldId}-hint` : undefined} className={clsx(fieldBase, 'appearance-none bg-no-repeat', error && 'border-crimson-500', className)} {...rest}>
        {children}
      </select>
    </Wrapper>
  )
})
Select.displayName = 'Select'

interface TextareaProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  label?: string
  hint?: string
  error?: string
}
export const Textarea = forwardRef<HTMLTextAreaElement, TextareaProps>(({ label, hint, error, className, id, required, ...rest }, ref) => {
  const autoId = useId()
  const fieldId = id ?? autoId
  return (
    <Wrapper label={label} hint={hint} error={error} required={required} id={fieldId}>
      <textarea ref={ref} id={fieldId} required={required} aria-invalid={error ? true : undefined} aria-describedby={error ? `${fieldId}-error` : hint ? `${fieldId}-hint` : undefined} className={clsx(fieldBase, 'h-24 py-2', error && 'border-crimson-500', className)} {...rest} />
    </Wrapper>
  )
})
Textarea.displayName = 'Textarea'
