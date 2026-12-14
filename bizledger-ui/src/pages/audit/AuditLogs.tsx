import { useEffect, useMemo, useState } from 'react'
import { ScrollText } from 'lucide-react'
import { PageHeader, EmptyState, Pagination } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import { TraceChip } from '@/components/ui/Trace'
import { Drawer } from '@/components/ui/Modal'
import { Input } from '@/components/ui/Field'
import { AuditLog } from '@/types'
import { auditApi } from '@/lib/mockApi'
import { formatDateTime } from '@/lib/utils'

const PAGE_SIZE = 7

export default function AuditLogs() {
  const [logs, setLogs] = useState<AuditLog[] | null>(null)
  const [query, setQuery] = useState('')
  const [page, setPage] = useState(1)
  const [selected, setSelected] = useState<AuditLog | null>(null)

  useEffect(() => {
    auditApi.listAuditLogs().then(setLogs)
  }, [])

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    if (!q) return logs ?? []
    return (logs ?? []).filter(
      (l) => l.actor.toLowerCase().includes(q) || l.action.includes(q) || l.entityId.toLowerCase().includes(q) || l.correlationId.includes(q)
    )
  }, [logs, query])

  const paged = filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE)
  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))

  return (
    <div>
      <PageHeader
        eyebrow="Audit trail"
        title="Audit logs"
        description="Unalterable event history — query by actor, entity, or correlation id for forensic review."
      />

      <div className="mb-4 max-w-sm">
        <Input
          placeholder="Search actor, action, entity, or trace id…"
          value={query}
          onChange={(e) => { setQuery(e.target.value); setPage(1) }}
        />
      </div>

      <Card>
        {logs === null ? (
          <TableSkeleton rows={6} cols={5} />
        ) : filtered.length === 0 ? (
          <EmptyState icon={<ScrollText className="h-5 w-5" />} title="No matching audit events" />
        ) : (
          <>
            <Table>
              <Thead>
                <tr>
                  <Th>Action</Th>
                  <Th>Entity</Th>
                  <Th>Actor</Th>
                  <Th>Trace</Th>
                  <Th>When</Th>
                </tr>
              </Thead>
              <tbody>
                {paged.map((l) => (
                  <Tr key={l.id} onClick={() => setSelected(l)}>
                    <Td className="font-mono-num text-xs font-medium text-ink-900">{l.action}</Td>
                    <Td className="text-sm text-slate-600">{l.entityType} · {l.entityId}</Td>
                    <Td className="text-sm text-slate-600">{l.actor}</Td>
                    <Td><TraceChip correlationId={l.correlationId} /></Td>
                    <Td className="text-xs text-slate-500">{formatDateTime(l.createdAt)}</Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
            <Pagination page={page} pageCount={pageCount} onChange={setPage} total={filtered.length} pageSize={PAGE_SIZE} />
          </>
        )}
      </Card>

      <Drawer open={!!selected} onClose={() => setSelected(null)} title={selected?.action ?? ''} subtitle={selected && `${selected.entityType} · ${selected.entityId}`}>
        {selected && (
          <div className="space-y-5">
            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="rounded-md bg-paper-100/60 p-3">
                <p className="text-slate-500">Actor</p>
                <p className="mt-0.5 font-medium text-ink-800">{selected.actor}</p>
              </div>
              <div className="rounded-md bg-paper-100/60 p-3">
                <p className="text-slate-500">Recorded</p>
                <p className="mt-0.5 font-medium text-ink-800">{formatDateTime(selected.createdAt)}</p>
              </div>
            </div>
            <div>
              <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">Before</p>
              <pre className="overflow-x-auto rounded-md bg-ink-950 p-3.5 font-mono-num text-[12px] text-ink-100/80">
                {selected.before ? JSON.stringify(selected.before, null, 2) : '// no prior state'}
              </pre>
            </div>
            <div>
              <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">After</p>
              <pre className="overflow-x-auto rounded-md bg-ink-950 p-3.5 font-mono-num text-[12px] text-ledger-500">
                {selected.after ? JSON.stringify(selected.after, null, 2) : '// no resulting state'}
              </pre>
            </div>
          </div>
        )}
      </Drawer>
    </div>
  )
}
