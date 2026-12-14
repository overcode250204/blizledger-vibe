import { useEffect, useState } from 'react'
import { AlertTriangle, GitCompareArrows, Timer, Unlock } from 'lucide-react'
import { PageHeader, EmptyState, SectionTabs } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import Badge from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { Modal } from '@/components/ui/Modal'
import { Input, Select } from '@/components/ui/Field'
import { InventoryAdjustment, InventoryItem, StockReservation } from '@/types'
import { inventoryApi } from '@/lib/mockApi'
import { relativeTime, clsx } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

export default function Inventory() {
  const [tab, setTab] = useState('stock')
  const [items, setItems] = useState<InventoryItem[] | null>(null)
  const [reservations, setReservations] = useState<StockReservation[] | null>(null)
  const [adjustments, setAdjustments] = useState<InventoryAdjustment[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [adjustTarget, setAdjustTarget] = useState<InventoryItem | null>(null)
  const { pushToast } = useUIStore()

  function reload() {
    setLoadError(null)
    Promise.all([
      inventoryApi.listInventory(),
      inventoryApi.listReservations(),
      inventoryApi.listAdjustments(),
    ]).then(([nextItems, nextReservations, nextAdjustments]) => {
      setItems(nextItems)
      setReservations(nextReservations)
      setAdjustments(nextAdjustments)
    }).catch((error: unknown) => {
      setLoadError(error instanceof Error ? error.message : 'Could not load inventory data.')
    })
  }
  useEffect(reload, [])

  const lowStock = items?.filter((i) => i.available <= i.reorderThreshold) ?? []

  async function releaseReservation(id: string) {
    await inventoryApi.release(id)
    reload()
    pushToast({ title: 'Reservation released', description: 'The reserved stock is available again.', variant: 'success' })
  }

  return (
    <div>
      <PageHeader
        eyebrow="Inventory control"
        title="Stock & reservations"
        description="Monitor stock levels, review active reservations and record adjustments."
      />

      {lowStock.length > 0 && (
        <div className="mb-5 flex items-center gap-3 rounded-lg border border-amber-500/25 bg-amber-50 px-4 py-3">
          <AlertTriangle className="h-4 w-4 shrink-0 text-amber-600" />
          <p className="text-sm text-amber-700">
            <span className="font-semibold">{lowStock.length} SKU{lowStock.length > 1 ? 's' : ''}</span> at or below reorder threshold — {lowStock.map((i) => i.sku).join(', ')}
          </p>
        </div>
      )}

      {loadError ? (
        <div role="alert" className="flex flex-col items-start gap-3 border-y border-crimson-500/20 bg-crimson-50/40 px-4 py-5 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <p className="text-sm font-semibold text-ink-900">Inventory data unavailable</p>
            <p className="mt-1 text-xs text-slate-600">{loadError}</p>
          </div>
          <Button size="sm" variant="secondary" onClick={reload}>Try again</Button>
        </div>
      ) : <Card>
        <div className="px-4 pt-2">
          <SectionTabs
            tabs={[
              { key: 'stock', label: 'Stock levels', count: items?.length },
              { key: 'reservations', label: 'Reservations', count: reservations?.filter((r) => r.status === 'active').length },
              { key: 'adjustments', label: 'Adjustment log', count: adjustments?.length },
            ]}
            active={tab}
            onChange={setTab}
          />
        </div>

        {tab === 'stock' &&
          (items === null ? (
            <TableSkeleton rows={6} cols={6} />
          ) : (
            <Table>
              <Thead>
                <tr>
                  <Th>SKU</Th>
                  <Th className="hidden md:table-cell">Warehouse</Th>
                  <Th align="right" className="hidden md:table-cell">On hand</Th>
                  <Th align="right" className="hidden md:table-cell">Reserved</Th>
                  <Th align="right">Available</Th>
                  <Th align="right" className="hidden md:table-cell">Version</Th>
                  <Th align="right">Actions</Th>
                </tr>
              </Thead>
              <tbody>
                {items.map((i) => (
                  <Tr key={i.productId}>
                    <Td>
                      <p className="font-medium text-ink-900">{i.productName}</p>
                      <p className="font-mono-num text-xs text-slate-500">{i.sku}</p>
                      <p className="mt-0.5 text-xs text-slate-600 md:hidden">On hand {i.onHand.toLocaleString()} · reserved {i.reserved.toLocaleString()}</p>
                    </Td>
                    <Td className="hidden text-sm text-slate-600 md:table-cell">{i.warehouse}</Td>
                    <Td align="right" className="hidden font-mono-num md:table-cell">{i.onHand.toLocaleString()}</Td>
                    <Td align="right" className="hidden font-mono-num text-amber-600 md:table-cell">{i.reserved.toLocaleString()}</Td>
                    <Td align="right" className={clsx('font-mono-num font-semibold', i.available <= i.reorderThreshold ? 'text-crimson-600' : 'text-ink-900')}>
                      {i.available.toLocaleString()}
                    </Td>
                    <Td align="right" className="hidden md:table-cell"><Badge tone="neutral">v{i.version}</Badge></Td>
                    <Td align="right">
                      <Button size="sm" variant="ghost" icon={<GitCompareArrows className="h-3.5 w-3.5" />} onClick={() => setAdjustTarget(i)}>
                        Adjust
                      </Button>
                    </Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
          ))}

        {tab === 'reservations' &&
          (reservations === null ? (
            <TableSkeleton rows={5} cols={5} />
          ) : reservations.length === 0 ? (
            <EmptyState icon={<Timer className="h-5 w-5" />} title="No reservations" />
          ) : (
            <Table>
              <Thead>
                <tr>
                  <Th>SKU</Th>
                  <Th align="right">Qty locked</Th>
                  <Th>Linked order</Th>
                  <Th>TTL</Th>
                  <Th>Status</Th>
                  <Th align="right">Actions</Th>
                </tr>
              </Thead>
              <tbody>
                {reservations.map((r) => (
                  <Tr key={r.id}>
                    <Td className="font-mono-num text-sm">{r.sku}</Td>
                    <Td align="right" className="font-mono-num">{r.qty}</Td>
                    <Td className="text-sm text-trace-600">{r.orderId ?? '—'}</Td>
                    <Td className="text-xs text-slate-500">{r.ttlSeconds}s window</Td>
                    <Td>
                      <Badge tone={r.status === 'active' ? 'warning' : r.status === 'released' ? 'success' : 'neutral'} dot>
                        {r.status}
                      </Badge>
                    </Td>
                    <Td align="right">
                      {r.status === 'active' && (
                        <Button size="sm" variant="ghost" icon={<Unlock className="h-3.5 w-3.5" />} onClick={() => releaseReservation(r.id)}>
                          Release
                        </Button>
                      )}
                    </Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
          ))}

        {tab === 'adjustments' &&
          (adjustments === null ? (
            <TableSkeleton rows={4} cols={4} />
          ) : adjustments.length === 0 ? (
            <EmptyState title="No adjustments recorded" />
          ) : (
            <Table>
              <Thead>
                <tr>
                  <Th>SKU</Th>
                  <Th align="right">Delta</Th>
                  <Th>Reason</Th>
                  <Th>Actor</Th>
                  <Th>When</Th>
                </tr>
              </Thead>
              <tbody>
                {adjustments.map((a) => (
                  <Tr key={a.id}>
                    <Td className="font-mono-num text-sm">{a.sku}</Td>
                    <Td align="right" className={clsx('font-mono-num font-semibold', a.delta >= 0 ? 'text-ledger-600' : 'text-crimson-600')}>
                      {a.delta >= 0 ? `+${a.delta}` : a.delta}
                    </Td>
                    <Td><Badge tone="neutral">{a.reason.replace('_', ' ')}</Badge></Td>
                    <Td className="text-sm text-slate-600">{a.actor}</Td>
                    <Td className="text-xs text-slate-500">{relativeTime(a.createdAt)}</Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
          ))}
      </Card>}

      <AdjustModal item={adjustTarget} onClose={() => setAdjustTarget(null)} onDone={reload} />
    </div>
  )
}

function AdjustModal({ item, onClose, onDone }: { item: InventoryItem | null; onClose: () => void; onDone: () => void }) {
  const [delta, setDelta] = useState(0)
  const [reason, setReason] = useState<InventoryAdjustment['reason']>('cycle_count')
  const [loading, setLoading] = useState(false)
  const { pushToast } = useUIStore()

  useEffect(() => {
    setDelta(0)
    setReason('cycle_count')
  }, [item?.productId])

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    if (!item || delta === 0) return
    setLoading(true)
    try {
      await inventoryApi.adjust(item.productId, delta, reason)
      onDone()
      onClose()
      pushToast({ title: 'Inventory adjusted', description: `${item.sku} stock level has been updated.`, variant: 'success' })
    } catch (error) {
      pushToast({ title: 'Inventory was not adjusted', description: error instanceof Error ? error.message : 'Could not update this stock level.', variant: 'error' })
    } finally {
      setLoading(false)
    }
  }

  return (
    <Modal
      open={!!item}
      onClose={onClose}
      title={`Adjust stock — ${item?.sku ?? ''}`}
      description="Applies a transactional correction and bumps the optimistic-lock version."
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button variant="primary" form="adjust-form" type="submit" loading={loading}>Apply adjustment</Button>
        </>
      }
    >
      <form id="adjust-form" onSubmit={submit} className="space-y-4">
        <Input
          label="Quantity delta"
          type="number"
          required
          value={delta}
          onChange={(e) => setDelta(Number(e.target.value))}
          hint="Use a negative number to remove stock (e.g. damage, cycle count shortfall)."
        />
        <Select label="Reason" value={reason} onChange={(e) => setReason(e.target.value as InventoryAdjustment['reason'])}>
          <option value="cycle_count">Cycle count</option>
          <option value="damage">Damage</option>
          <option value="restock">Restock</option>
          <option value="correction">Correction</option>
        </Select>
      </form>
    </Modal>
  )
}
