import { useCallback, useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ArrowLeft, Ban, Check, CheckCircle2, CircleDashed, Loader2, RotateCcw, Send, XCircle } from 'lucide-react'
import { Card, CardHeader } from '@/components/ui/Card'
import { StatusBadge } from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { TraceThread } from '@/components/ui/Trace'
import { Order } from '@/types'
import { ordersApi } from '@/lib/mockApi'
import { formatCurrency, formatDateTime, clsx } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

const STEP_ICON: Record<string, React.ReactNode> = {
  completed: <CheckCircle2 className="h-4 w-4 text-ledger-500" />,
  in_progress: <Loader2 className="h-4 w-4 animate-spin text-trace-500" />,
  pending: <CircleDashed className="h-4 w-4 text-slate-400" />,
  compensated: <RotateCcw className="h-4 w-4 text-amber-500" />,
  failed: <XCircle className="h-4 w-4 text-crimson-500" />,
}

export default function OrderDetail() {
  const { id } = useParams()
  const navigate = useNavigate()
  const [order, setOrder] = useState<Order | null | undefined>(undefined)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const { pushToast } = useUIStore()

  const reload = useCallback(async () => {
    if (!id) return
    try {
      setOrder((await ordersApi.getOrder(id)) ?? null)
      setLoadError(null)
    } catch (error) {
      setOrder(null)
      setLoadError(error instanceof Error ? error.message : 'Could not load order.')
    }
  }, [id])
  useEffect(() => { void reload() }, [reload])

  async function act(action: 'submit' | 'approve' | 'cancel') {
    if (!id) return
    setBusy(true)
    const fn = action === 'submit' ? ordersApi.submit : action === 'approve' ? ordersApi.approve : ordersApi.cancel
    try {
      const updated = await fn(id)
      setOrder(updated)
      pushToast({
        title: action === 'approve' && updated.status === 'PENDING_APPROVAL'
          ? 'Approval recorded'
          : `Order ${action === 'cancel' ? 'cancelled' : action === 'approve' ? 'approved' : 'submitted'}`,
        description: action === 'approve' && updated.status === 'PENDING_APPROVAL'
          ? `Approval ${updated.approvalLevel ?? 1} of ${updated.requiredApprovals ?? 1} recorded.`
          : action === 'submit' ? 'The order is now in the approval queue.' : 'The order status has been updated.',
        variant: 'success',
      })
    } catch (error) {
      void reload()
      pushToast({
        title: `Could not ${action} order`,
        description: error instanceof Error ? error.message : 'The request failed. Try again.',
        variant: 'error',
      })
    } finally {
      setBusy(false)
    }
  }

  if (order === undefined) {
    return <div className="h-96 animate-pulse rounded-lg bg-ink-600/5" />
  }
  if (order === null) {
    return <p role={loadError ? 'alert' : undefined} className={loadError ? 'text-sm text-crimson-700' : 'text-sm text-slate-600'}>{loadError ? `Could not load order: ${loadError}` : 'Order not found.'}</p>
  }

  const trace = ordersApi.traceFor(order)

  return (
    <div>
      <button onClick={() => navigate('/orders')} className="mb-4 flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-ink-900">
        <ArrowLeft className="h-3.5 w-3.5" /> Back to orders
      </button>

      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-3">
            <h1 className="font-display text-2xl font-bold text-ink-900">{order.code}</h1>
            <StatusBadge status={order.status} kind="order" />
          </div>
          {order.status === 'PENDING_APPROVAL' && order.requiredApprovals !== undefined && (
            <p className="mt-1 text-sm text-amber-700">
              Approval {order.approvalLevel ?? 0} of {order.requiredApprovals}
              {order.requiredApprovalRoles?.[(order.approvalLevel ?? 0)] && ` · next: ${order.requiredApprovalRoles[order.approvalLevel ?? 0]} or higher`}
            </p>
          )}
          <p className="mt-1 text-sm text-slate-600">{order.customerName} · created {formatDateTime(order.createdAt)}</p>
        </div>
        <div className="flex gap-2">
          {order.status === 'DRAFT' && (
            <Button variant="primary" icon={<Send className="h-3.5 w-3.5" />} loading={busy} onClick={() => act('submit')}>Submit order</Button>
          )}
          {order.status === 'PENDING_APPROVAL' && (
            <>
              <Button variant="danger" icon={<Ban className="h-3.5 w-3.5" />} loading={busy} onClick={() => act('cancel')}>Cancel</Button>
              <Button variant="primary" icon={<Check className="h-3.5 w-3.5" />} loading={busy} onClick={() => act('approve')}>Approve</Button>
            </>
          )}
          {(order.status === 'APPROVED' || order.status === 'FULFILLING') && (
            <Button variant="danger" icon={<Ban className="h-3.5 w-3.5" />} loading={busy} onClick={() => act('cancel')}>Cancel order</Button>
          )}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
        <div className="space-y-5 lg:col-span-2">
          <Card>
            <CardHeader title="Line items" subtitle={`${order.lineItems.length} SKU line(s)`} />
            <table className="w-full text-sm">
              <thead className="bg-paper-100/60 text-xs text-slate-500">
                <tr>
                  <th className="px-5 py-2.5 text-left">Product</th>
                  <th className="px-5 py-2.5 text-right">Qty</th>
                  <th className="px-5 py-2.5 text-right">Unit price</th>
                  <th className="px-5 py-2.5 text-right">Subtotal</th>
                </tr>
              </thead>
              <tbody>
                {order.lineItems.map((li) => (
                  <tr key={li.productId} className="border-t border-ink-600/8">
                    <td className="px-5 py-3">
                      <p className="font-medium text-ink-900">{li.name}</p>
                      <p className="font-mono-num text-xs text-slate-500">{li.sku}</p>
                    </td>
                    <td className="px-5 py-3 text-right font-mono-num">{li.qty}</td>
                    <td className="px-5 py-3 text-right font-mono-num">{formatCurrency(li.unitPrice, order.currency)}</td>
                    <td className="px-5 py-3 text-right font-mono-num font-semibold text-ink-900">{formatCurrency(li.qty * li.unitPrice, order.currency)}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr className="border-t border-ink-600/10 bg-paper-100/40">
                  <td colSpan={3} className="px-5 py-3 text-right text-sm font-semibold text-ink-700">Total</td>
                  <td className="px-5 py-3 text-right font-mono-num text-base font-bold text-ledger-600">{formatCurrency(order.totalValue, order.currency)}</td>
                </tr>
              </tfoot>
            </table>
          </Card>

          {order.history && order.history.length > 0 && (
            <Card>
              <CardHeader title="Approval and status history" subtitle="Recorded by the order service" />
              <ol className="divide-y divide-ink-600/8 px-5">
                {order.history.map((entry, index) => (
                  <li key={`${entry.changedAt}-${index}`} className="py-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="text-sm font-medium text-ink-900">
                        {entry.fromStatus ? `${entry.fromStatus.replace(/_/g, ' ')} → ` : ''}{entry.toStatus.replace(/_/g, ' ')}
                      </p>
                      <time className="text-xs text-slate-500">{formatDateTime(entry.changedAt)}</time>
                    </div>
                    <p className="mt-1 text-sm text-slate-600">{entry.reason}</p>
                    {entry.changedBy && <p className="mt-1 font-mono-num text-[11px] text-slate-400">Actor {entry.changedBy}</p>}
                  </li>
                ))}
              </ol>
            </Card>
          )}
          {trace.spans.length > 0 && <TraceThread trace={trace} />}
        </div>

        <Card>
          <CardHeader title="Saga lifecycle" subtitle="Choreographed via outbox_events → Kafka → inbox_events" />
          <div className="p-5">
            {order.saga.length > 0 ? <ol className="space-y-5">
              {order.saga.map((step, i) => (
                <li key={i} className="relative flex gap-3 pl-1">
                  {i < order.saga.length - 1 && <span className="absolute left-[9px] top-6 h-full w-px bg-ink-600/10" />}
                  <span className="mt-0.5 shrink-0">{STEP_ICON[step.status]}</span>
                  <div className="min-w-0">
                    <p className={clsx('text-sm font-medium', step.status === 'pending' ? 'text-slate-400' : 'text-ink-900')}>{step.step}</p>
                    <p className="text-xs text-slate-500">{step.service}</p>
                    {step.at && <p className="mt-0.5 font-mono-num text-[11px] text-slate-400">{formatDateTime(step.at)}</p>}
                  </div>
                </li>
              ))}
            </ol> : <p className="text-sm text-slate-500">No downstream Saga snapshot is available on this order response.</p>}
          </div>
        </Card>
      </div>
    </div>
  )
}
