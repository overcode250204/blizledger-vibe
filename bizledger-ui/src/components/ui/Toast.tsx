import { CheckCircle2, XCircle, Info, X } from 'lucide-react'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

const ICONS = {
  success: <CheckCircle2 className="h-4.5 w-4.5 text-ledger-500" />,
  error: <XCircle className="h-4.5 w-4.5 text-crimson-500" />,
  info: <Info className="h-4.5 w-4.5 text-trace-500" />,
}

export default function ToastContainer() {
  const { toasts, dismissToast } = useUIStore()
  return (
    <div aria-live="polite" className="pointer-events-none fixed inset-x-4 top-4 z-[100] flex flex-col gap-2 sm:left-auto sm:w-80">
      {toasts.map((t) => (
        <div
          key={t.id}
          role="status"
          className={clsx(
            'pointer-events-auto flex items-start gap-2.5 rounded-md border border-ink-600/10 bg-white p-3.5 shadow-pop animate-toastIn'
          )}
        >
          <span className="mt-0.5">{ICONS[t.variant]}</span>
          <div className="flex-1">
            <p className="text-sm font-medium text-ink-900">{t.title}</p>
            {t.description && <p className="mt-0.5 text-xs text-slate-600">{t.description}</p>}
          </div>
          <button onClick={() => dismissToast(t.id)} aria-label="Dismiss notification" className="text-slate-400 hover:text-ink-700">
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      ))}
    </div>
  )
}
