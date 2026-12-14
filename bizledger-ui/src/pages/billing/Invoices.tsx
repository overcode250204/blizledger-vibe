import { useEffect, useMemo, useState } from 'react'
import { CreditCard, Receipt, ShieldCheck, Zap } from 'lucide-react'
import { PageHeader, EmptyState, Pagination } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import { StatusBadge } from '@/components/ui/Badge'
import Badge from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { Drawer } from '@/components/ui/Modal'
import { Invoice, PaymentEvent } from '@/types'
import { billingApi } from '@/lib/mockApi'
import { formatCurrency, formatDate, relativeTime } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

const PAGE_SIZE = 6

export default function Invoices() {
  const [invoices, setInvoices] = useState<Invoice[] | null>(null)
  const [page, setPage] = useState(1)
  const [selected, setSelected] = useState<Invoice | null>(null)

  function reload() {
    billingApi.listInvoices().then(setInvoices)
  }
  useEffect(reload, [])

  const paged = useMemo(() => (invoices ?? []).slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE), [invoices, page])
  const pageCount = Math.max(1, Math.ceil((invoices?.length ?? 0) / PAGE_SIZE))
  const totalOutstanding = invoices?.filter((i) => i.status === 'issued' || i.status === 'overdue').reduce((s, i) => s + i.amount, 0) ?? 0

  return (
    <div>
      <PageHeader
        eyebrow="Billing and payments"
        title="Invoices"
        description="Commercial invoices generated from fulfillment workflows, with idempotent payment webhooks."
      />

      <div className="mb-5 grid grid-cols-1 gap-4 sm:grid-cols-3">
        <Card className="p-5">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Outstanding</p>
          <p className="mt-2 font-mono-num text-xl font-semibold text-crimson-600">{formatCurrency(totalOutstanding)}</p>
        </Card>
        <Card className="p-5">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Paid this cycle</p>
          <p className="mt-2 font-mono-num text-xl font-semibold text-ledger-600">
            {formatCurrency(invoices?.filter((i) => i.status === 'paid').reduce((s, i) => s + i.amount, 0) ?? 0)}
          </p>
        </Card>
        <Card className="p-5">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Invoices issued</p>
          <p className="mt-2 font-mono-num text-xl font-semibold text-ink-900">{invoices?.length ?? '—'}</p>
        </Card>
      </div>

      <Card>
        {invoices === null ? (
          <TableSkeleton rows={5} cols={6} />
        ) : invoices.length === 0 ? (
          <EmptyState icon={<Receipt className="h-5 w-5" />} title="No invoices yet" />
        ) : (
          <>
            <Table>
              <Thead>
                <tr>
                  <Th>Invoice</Th>
                  <Th>Customer</Th>
                  <Th>Order</Th>
                  <Th align="right">Amount</Th>
                  <Th>Status</Th>
                  <Th>Due</Th>
                </tr>
              </Thead>
              <tbody>
                {paged.map((inv) => (
                  <Tr key={inv.id} onClick={() => setSelected(inv)}>
                    <Td className="font-mono-num text-sm font-medium text-ink-900">{inv.number}</Td>
                    <Td className="text-sm text-slate-600">{inv.customerName}</Td>
                    <Td className="text-sm text-trace-600">{inv.orderCode}</Td>
                    <Td align="right" className="font-mono-num">{formatCurrency(inv.amount, inv.currency)}</Td>
                    <Td><StatusBadge status={inv.status} kind="invoice" /></Td>
                    <Td className="text-xs text-slate-500">{formatDate(inv.dueAt)}</Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
            <Pagination page={page} pageCount={pageCount} onChange={setPage} total={invoices.length} pageSize={PAGE_SIZE} />
          </>
        )}
      </Card>

      <InvoiceDrawer invoice={selected} onClose={() => setSelected(null)} onChanged={reload} />
    </div>
  )
}

function InvoiceDrawer({ invoice, onClose, onChanged }: { invoice: Invoice | null; onClose: () => void; onChanged: () => void }) {
  const [payments, setPayments] = useState<PaymentEvent[]>([])
  const [busy, setBusy] = useState<'create' | 'webhook' | null>(null)
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID())
  const { pushToast } = useUIStore()
  const invoiceId = invoice?.id

  useEffect(() => {
    if (invoiceId) setIdempotencyKey(crypto.randomUUID())
  }, [invoiceId])

  function reload() {
    if (!invoice) return
    billingApi.listPayments(invoice.id).then(setPayments)
  }
  useEffect(() => {
    if (!invoiceId) return
    billingApi.listPayments(invoiceId).then(setPayments)
  }, [invoiceId])

  async function createPayment() {
    if (!invoice) return
    setBusy('create')
    try {
      await billingApi.mockCreatePayment(invoice.id, invoice.amount, idempotencyKey)
      reload()
      onChanged()
      pushToast({ title: 'Sandbox intent created', description: 'A signed sandbox success callback is required to mark the invoice paid.', variant: 'success' })
    } catch (error) {
      pushToast({ title: 'Payment unavailable', description: error instanceof Error ? error.message : 'Payment request failed.', variant: 'error' })
    } finally {
      setBusy(null)
    }
  }

  async function fireWebhook(key: string) {
    setBusy('webhook')
    try {
      const evt = await billingApi.mockWebhookSuccess(key)
      reload()
      onChanged()
      pushToast({
        title: evt.status === 'duplicate_ignored' ? 'Duplicate webhook ignored' : 'Payment confirmed',
        description: evt.status === 'duplicate_ignored' ? 'No second payment was recorded.' : 'The invoice status has been refreshed.',
        variant: evt.status === 'duplicate_ignored' ? 'info' : 'success',
      })
    } catch (error) {
      pushToast({ title: 'Webhook unavailable', description: error instanceof Error ? error.message : 'Webhook request failed.', variant: 'error' })
    } finally {
      setBusy(null)
    }
  }

  return (
    <Drawer open={!!invoice} onClose={onClose} title={invoice?.number ?? ''} subtitle={invoice && `${invoice.customerName} · Order ${invoice.orderCode}`}>
      {invoice && (
        <div className="space-y-6">
          <div className="flex items-center justify-between rounded-md bg-paper-100/60 p-4">
            <div>
              <p className="text-xs text-slate-500">Amount due</p>
              <p className="font-mono-num text-2xl font-bold text-ink-900">{formatCurrency(invoice.amount, invoice.currency)}</p>
            </div>
            <StatusBadge status={invoice.status} kind="invoice" />
          </div>

          <div>
            <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">
              <CreditCard className="h-3.5 w-3.5" /> Payment events
            </p>
            <div className="space-y-2">
              {payments.length === 0 && <p className="text-sm text-slate-500">No payment attempts recorded yet.</p>}
              {payments.map((p) => (
                <div key={p.id} className="flex items-center justify-between rounded-md border border-ink-600/10 px-3 py-2.5">
                  <div>
                    <p className="text-sm text-ink-800">{p.provider}</p>
                    <p className="font-mono-num text-[11px] text-slate-500">{p.idempotencyKey} · {relativeTime(p.createdAt)}</p>
                  </div>
                  <Badge
                    tone={p.status === 'succeeded' ? 'success' : p.status === 'failed' ? 'danger' : p.status === 'duplicate_ignored' ? 'neutral' : 'info'}
                    dot
                  >
                    {p.status.replace('_', ' ')}
                  </Badge>
                </div>
              ))}
            </div>
          </div>

          <div className="rounded-md border border-trace-500/20 bg-trace-50/40 p-4">
            <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-trace-600">
              <ShieldCheck className="h-3.5 w-3.5" /> Idempotency sandbox
            </p>
            <p className="mb-3 text-xs text-slate-600">
              Sandbox payments require <code>payment.sandbox.enabled</code>. The mock-success action simulates a signed sandbox callback; external provider webhooks are not configured.
            </p>
            <div className="flex flex-wrap gap-2">
              <Button size="sm" variant="secondary" loading={busy === 'create'} onClick={createPayment}>Run sandbox payment</Button>
              {payments[0]?.status === 'created' && (
                <Button size="sm" variant="primary" icon={<Zap className="h-3.5 w-3.5" />} loading={busy === 'webhook'} onClick={() => fireWebhook(payments[0].idempotencyKey)}>
                  Fire webhook: mock-success
                </Button>
              )}
            </div>
          </div>
        </div>
      )}
    </Drawer>
  )
}
