import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ClipboardList, PlusCircle } from 'lucide-react'
import { PageHeader, EmptyState, Pagination, SectionTabs } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import { StatusBadge } from '@/components/ui/Badge'
import { TraceChip } from '@/components/ui/Trace'
import Button from '@/components/ui/Button'
import { Order, OrderStatus } from '@/types'
import { ordersApi } from '@/lib/mockApi'
import { formatCurrency, relativeTime } from '@/lib/utils'

const PAGE_SIZE = 6
const FILTERS: { key: string; label: string }[] = [
  { key: 'all', label: 'All orders' },
  { key: 'PENDING_APPROVAL', label: 'Pending approval' },
  { key: 'APPROVED_PENDING_INVENTORY', label: 'Reserving stock' },
  { key: 'APPROVED', label: 'Approved' },
  { key: 'COMPLETED', label: 'Completed' },
  { key: 'APPROVAL_FAILED', label: 'Approval failed' },
  { key: 'PAYMENT_FAILED', label: 'Payment failed' },
  { key: 'CANCELLED', label: 'Cancelled' },
]

export default function Orders() {
  const [orders, setOrders] = useState<Order[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [filter, setFilter] = useState('all')
  const [page, setPage] = useState(1)
  const navigate = useNavigate()

  useEffect(() => {
    ordersApi.listOrders().then(setOrders).catch((error: unknown) => {
      setLoadError(error instanceof Error ? error.message : 'Could not load orders.')
      setOrders([])
    })
  }, [])

  const filtered = useMemo(
    () => (orders ?? []).filter((o) => filter === 'all' || o.status === (filter as OrderStatus)),
    [orders, filter]
  )
  const paged = filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)
  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))

  const counts = useMemo(() => {
    const map: Record<string, number> = { all: orders?.length ?? 0 }
    orders?.forEach((o) => (map[o.status] = (map[o.status] ?? 0) + 1))
    return map
  }, [orders])

  return (
    <div>
      <PageHeader
        eyebrow="Order lifecycle"
        title="Orders"
        description="Manage order approvals, fulfillment and cancellations from one queue."
        action={<Button variant="primary" icon={<PlusCircle className="h-4 w-4" />}>New draft order</Button>}
      />

      <Card>
        <div className="px-4 pt-2">
          <SectionTabs
            tabs={FILTERS.map((f) => ({ key: f.key, label: f.label, count: counts[f.key] }))}
            active={filter}
            onChange={(k) => { setFilter(k); setPage(1) }}
          />
        </div>

        {loadError ? (
          <div role="alert" className="p-6 text-sm text-crimson-700">Could not load orders: {loadError}</div>
        ) : orders === null ? (
          <TableSkeleton rows={6} cols={6} />
        ) : filtered.length === 0 ? (
          <EmptyState icon={<ClipboardList className="h-5 w-5" />} title="No orders in this state" />
        ) : (
          <>
            <Table>
              <Thead>
                <tr>
                  <Th>Order</Th>
                  <Th className="hidden md:table-cell">Customer</Th>
                  <Th align="right" className="hidden sm:table-cell">Value</Th>
                  <Th>Status</Th>
                  <Th className="hidden lg:table-cell">Trace</Th>
                  <Th className="hidden sm:table-cell">Updated</Th>
                </tr>
              </Thead>
              <tbody>
                {paged.map((o) => (
                  <Tr key={o.id} onClick={() => navigate(`/orders/${o.id}`)}>
                    <Td>
                      <p className="font-medium text-ink-900">{o.code}</p>
                      <p className="max-w-[190px] truncate text-xs text-slate-600 md:hidden">{o.customerName}</p>
                    </Td>
                    <Td className="hidden text-sm text-slate-600 md:table-cell">{o.customerName}</Td>
                    <Td align="right" className="hidden font-mono-num sm:table-cell">{formatCurrency(o.totalValue, o.currency)}</Td>
                    <Td><StatusBadge status={o.status} kind="order" /></Td>
                    <Td className="hidden lg:table-cell"><TraceChip correlationId={o.correlationId} /></Td>
                    <Td className="hidden text-xs text-slate-500 sm:table-cell">{relativeTime(o.updatedAt)}</Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
            <Pagination page={page} pageCount={pageCount} onChange={setPage} total={filtered.length} pageSize={PAGE_SIZE} />
          </>
        )}
      </Card>
    </div>
  )
}
