import { clsx } from '@/lib/utils'

type Tone = 'neutral' | 'success' | 'warning' | 'danger' | 'info' | 'brand'

const toneClasses: Record<Tone, string> = {
  neutral: 'bg-paper-100 text-ink-700',
  success: 'bg-ledger-50 text-ledger-700',
  warning: 'bg-amber-50 text-amber-600',
  danger: 'bg-crimson-50 text-crimson-600',
  info: 'bg-trace-50 text-trace-600',
  brand: 'bg-ink-900 text-paper-50',
}

export default function Badge({
  children,
  tone = 'neutral',
  dot = false,
  className,
}: {
  children: React.ReactNode
  tone?: Tone
  dot?: boolean
  className?: string
}) {
  return (
    <span
      className={clsx(
        'inline-flex items-center gap-1.5 rounded-sm px-2 py-0.5 text-[11px] font-medium whitespace-nowrap',
        toneClasses[tone],
        className
      )}
    >
      {dot && (
        <span
          className={clsx(
            'h-1.5 w-1.5 rounded-full',
            tone === 'success' && 'bg-ledger-500',
            tone === 'warning' && 'bg-amber-500',
            tone === 'danger' && 'bg-crimson-500',
            tone === 'info' && 'bg-trace-500',
            tone === 'neutral' && 'bg-slate-500',
            tone === 'brand' && 'bg-paper-50'
          )}
        />
      )}
      {children}
    </span>
  )
}

const ORDER_STATUS_TONE: Record<string, Tone> = {
  DRAFT: 'neutral',
  PENDING_APPROVAL: 'warning',
  APPROVED_PENDING_INVENTORY: 'warning',
  APPROVED: 'info',
  PAYMENT_FAILED: 'danger',
  APPROVAL_FAILED: 'danger',
  FULFILLING: 'info',
  COMPLETED: 'success',
  CANCELLED: 'danger',
}

const INVOICE_STATUS_TONE: Record<string, Tone> = {
  draft: 'neutral',
  issued: 'info',
  paid: 'success',
  overdue: 'danger',
  void: 'neutral',
}

const PRODUCT_STATUS_TONE: Record<string, Tone> = {
  active: 'success',
  draft: 'neutral',
  inactive: 'danger',
}

const USER_STATUS_TONE: Record<string, Tone> = {
  active: 'success',
  locked: 'danger',
  invited: 'warning',
}

export function StatusBadge({ status, kind }: { status: string; kind: 'order' | 'invoice' | 'product' | 'user' }) {
  const map =
    kind === 'order' ? ORDER_STATUS_TONE : kind === 'invoice' ? INVOICE_STATUS_TONE : kind === 'product' ? PRODUCT_STATUS_TONE : USER_STATUS_TONE
  const tone = map[status] ?? 'neutral'
  return (
    <Badge tone={tone} dot>
      {status.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}
    </Badge>
  )
}
