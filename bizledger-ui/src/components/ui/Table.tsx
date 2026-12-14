import { clsx } from '@/lib/utils'

export function Table({ children }: { children: React.ReactNode }) {
  return (
    <div className="overflow-x-auto" role="region" aria-label="Data table, scroll horizontally when needed" tabIndex={0}>
      <table className="w-full border-collapse text-sm">{children}</table>
    </div>
  )
}

export function Thead({ children }: { children: React.ReactNode }) {
  return <thead className="border-b border-ink-600/12 bg-paper-50">{children}</thead>
}

export function Th({ children, className, align = 'left' }: { children: React.ReactNode; className?: string; align?: 'left' | 'right' | 'center' }) {
  return (
    <th
      scope="col"
      className={clsx(
        'whitespace-nowrap px-2 py-2.5 text-[11px] font-semibold tracking-wide text-slate-600 sm:px-4',
        align === 'right' && 'text-right',
        align === 'center' && 'text-center',
        align === 'left' && 'text-left',
        className
      )}
    >
      {children}
    </th>
  )
}

export function Td({ children, className, align = 'left' }: { children: React.ReactNode; className?: string; align?: 'left' | 'right' | 'center' }) {
  return (
    <td
      className={clsx(
        'whitespace-nowrap px-2 py-3 text-ink-800 sm:px-4',
        align === 'right' && 'text-right',
        align === 'center' && 'text-center',
        className
      )}
    >
      {children}
    </td>
  )
}

export function Tr({ children, onClick, className }: { children: React.ReactNode; onClick?: () => void; className?: string }) {
  return (
    <tr
      onClick={onClick}
      className={clsx(
        'border-b border-ink-600/8 last:border-0',
        onClick && 'cursor-pointer transition-colors hover:bg-ledger-50/40',
        className
      )}
    >
      {children}
    </tr>
  )
}

export function TableSkeleton({ rows = 5, cols = 5 }: { rows?: number; cols?: number }) {
  return (
    <div className="animate-pulse divide-y divide-ink-600/8" role="status" aria-label="Loading table data" aria-busy="true">
      <span className="sr-only">Loading table data</span>
      {Array.from({ length: rows }).map((_, r) => (
        <div key={r} className="flex gap-4 px-4 py-3.5">
          {Array.from({ length: cols }).map((_, c) => (
            <div key={c} className="h-3.5 flex-1 rounded bg-ink-600/8" />
          ))}
        </div>
      ))}
    </div>
  )
}
