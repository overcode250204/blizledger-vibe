import { clsx } from '@/lib/utils'

export function Card({ children, className }: { children: React.ReactNode; className?: string }) {
  return (
    <div className={clsx('rounded-md border border-ink-600/12 bg-white', className)}>{children}</div>
  )
}

export function CardHeader({
  title,
  subtitle,
  action,
}: {
  title: string
  subtitle?: string
  action?: React.ReactNode
}) {
  return (
    <div className="flex items-start justify-between gap-4 border-b border-ink-600/10 px-4 py-3.5 sm:px-5">
      <div>
        <h3 className="font-display text-sm font-semibold text-ink-900">{title}</h3>
        {subtitle && <p className="mt-0.5 text-xs text-slate-600">{subtitle}</p>}
      </div>
      {action}
    </div>
  )
}

export function StatCard({
  label,
  value,
  delta,
  deltaTone = 'success',
}: {
  label: string
  value: string
  delta?: string
  deltaTone?: 'success' | 'danger' | 'neutral'
}) {
  return (
    <div className="min-w-0 border-t border-ink-600/20 pt-3">
      <div className="text-xs font-medium text-slate-600">{label}</div>
      <div className="mt-1.5 break-words font-mono-num text-xl font-semibold leading-tight text-ink-900 sm:text-2xl">{value}</div>
      {delta && (
        <div
          className={clsx(
            'mt-1.5 text-xs leading-5',
            deltaTone === 'success' && 'text-ledger-600',
            deltaTone === 'danger' && 'text-crimson-600',
            deltaTone === 'neutral' && 'text-slate-500'
          )}
        >
          {delta}
        </div>
      )}
    </div>
  )
}
