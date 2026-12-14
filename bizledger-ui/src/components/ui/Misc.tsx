import { useRef } from 'react'
import { ChevronLeft, ChevronRight, Inbox } from 'lucide-react'
import Button from './Button'
import { clsx } from '@/lib/utils'

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon?: React.ReactNode
  title: string
  description?: string
  action?: React.ReactNode
}) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 px-6 py-16 text-center" role="status">
      <div aria-hidden="true" className="flex h-10 w-10 items-center justify-center rounded-md border border-ink-600/10 bg-paper-50 text-slate-600">
        {icon ?? <Inbox className="h-5 w-5" />}
      </div>
      <div>
        <p className="font-display text-sm font-semibold text-ink-900">{title}</p>
        {description && <p className="mx-auto mt-1 max-w-sm text-sm text-slate-600">{description}</p>}
      </div>
      {action}
    </div>
  )
}

export function Pagination({
  page,
  pageCount,
  onChange,
  total,
  pageSize,
}: {
  page: number
  pageCount: number
  onChange: (page: number) => void
  total: number
  pageSize: number
}) {
  const start = total === 0 ? 0 : (page - 1) * pageSize + 1
  const end = Math.min(page * pageSize, total)
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 border-t border-ink-600/10 px-4 py-3">
      <p className="text-xs text-slate-500">
        Showing <span className="font-medium text-ink-800">{start}–{end}</span> of{' '}
        <span className="font-medium text-ink-800">{total}</span>
      </p>
      <div className="flex items-center gap-1.5">
        <Button size="sm" variant="ghost" disabled={page <= 1} onClick={() => onChange(page - 1)} aria-label="Previous page">
          <ChevronLeft className="h-4 w-4" />
        </Button>
        <span className="px-1 text-xs font-medium text-ink-700">
          {page} / {Math.max(pageCount, 1)}
        </span>
        <Button size="sm" variant="ghost" disabled={page >= pageCount} onClick={() => onChange(page + 1)} aria-label="Next page">
          <ChevronRight className="h-4 w-4" />
        </Button>
      </div>
    </div>
  )
}

export function PageHeader({
  eyebrow,
  title,
  description,
  action,
}: {
  eyebrow?: string
  title: string
  description?: string
  action?: React.ReactNode
}) {
  return (
    <div className="mb-6 flex flex-col items-start justify-between gap-4 sm:flex-row sm:items-end">
      <div className="min-w-0">
        {eyebrow && <p className="mb-1 text-[11px] font-medium text-slate-600">{eyebrow}</p>}
        <h1 className="font-display text-[26px] font-semibold leading-tight tracking-[-0.025em] text-ink-950">{title}</h1>
        {description && <p className="mt-1.5 max-w-2xl text-[13px] leading-5 text-slate-600">{description}</p>}
      </div>
      {action && <div className="flex w-full flex-wrap gap-2 sm:w-auto sm:shrink-0">{action}</div>}
    </div>
  )
}

export function SectionTabs({
  tabs,
  active,
  onChange,
}: {
  tabs: { key: string; label: string; count?: number }[]
  active: string
  onChange: (key: string) => void
}) {
  const tabRefs = useRef<Array<HTMLButtonElement | null>>([])

  function handleTabKeyDown(event: React.KeyboardEvent<HTMLDivElement>) {
    const currentIndex = tabRefs.current.indexOf(event.target as HTMLButtonElement)
    if (currentIndex < 0 || tabs.length < 2) return

    let nextIndex = currentIndex
    if (event.key === 'ArrowRight') nextIndex = (currentIndex + 1) % tabs.length
    else if (event.key === 'ArrowLeft') nextIndex = (currentIndex - 1 + tabs.length) % tabs.length
    else if (event.key === 'Home') nextIndex = 0
    else if (event.key === 'End') nextIndex = tabs.length - 1
    else return

    event.preventDefault()
    onChange(tabs[nextIndex].key)
    tabRefs.current[nextIndex]?.focus()
  }

  return (
    <div role="tablist" aria-label="View sections" onKeyDown={handleTabKeyDown} className="flex items-center gap-1 overflow-x-auto border-b border-ink-600/10">
      {tabs.map((t, index) => (
        <button
          key={t.key}
          ref={(element) => { tabRefs.current[index] = element }}
          role="tab"
          aria-selected={active === t.key}
          tabIndex={active === t.key ? 0 : -1}
          onClick={() => onChange(t.key)}
          className={clsx(
            'relative flex shrink-0 items-center gap-1.5 whitespace-nowrap px-3 py-2.5 text-sm font-medium transition-colors',
            active === t.key ? 'text-ink-900' : 'text-slate-500 hover:text-ink-700'
          )}
        >
          {t.label}
          {typeof t.count === 'number' && (
            <span className={clsx('rounded-sm px-1.5 py-0.5 text-[11px]', active === t.key ? 'bg-ink-900 text-white' : 'bg-paper-100 text-slate-600')}>
              {t.count}
            </span>
          )}
          {active === t.key && <span className="absolute inset-x-0 -bottom-px h-0.5 rounded-full bg-ledger-500" />}
        </button>
      ))}
    </div>
  )
}
