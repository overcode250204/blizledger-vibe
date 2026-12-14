import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  LineChart, Line, BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid,
} from 'recharts'
import { AlertCircle, Activity, Download, RefreshCcw } from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader, StatCard } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { StatusBadge } from '@/components/ui/Badge'
import { DashboardMetrics } from '@/types'
import { opsApi } from '@/lib/mockApi'
import { formatCurrency } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

export default function Dashboard() {
  const [metrics, setMetrics] = useState<DashboardMetrics | null>(null)
  const [metricsError, setMetricsError] = useState<string | null>(null)
  const [exporting, setExporting] = useState(false)
  const [reconciling, setReconciling] = useState(false)
  const { pushToast } = useUIStore()
  const navigate = useNavigate()

  const loadMetrics = useCallback(async () => {
    setMetricsError(null)
    try {
      setMetrics(await opsApi.dashboard())
    } catch (error) {
      setMetricsError(error instanceof Error ? error.message : 'Could not load dashboard data.')
    }
  }, [])

  useEffect(() => {
    void loadMetrics()
  }, [loadMetrics])

  async function handleExport() {
    const exportPassword = window.prompt('Choose a password of at least 12 characters for the encrypted Excel file.')
    if (exportPassword == null) return
    setExporting(true)
    try {
      const res = await opsApi.exportRevenueExcel(exportPassword)
      if (res.blob) {
        const objectUrl = URL.createObjectURL(res.blob)
        const link = document.createElement('a')
        link.href = objectUrl
        link.download = res.fileName
        link.click()
        URL.revokeObjectURL(objectUrl)
      }
      pushToast({ title: 'Revenue export downloaded', description: `${res.fileName}${res.correlationId !== 'not-provided' ? ` · ${res.correlationId}` : ''}`, variant: 'success' })
    } catch (error) {
      pushToast({ title: 'Revenue export failed', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setExporting(false)
    }
  }

  async function handleReconcile() {
    setReconciling(true)
    try {
      const res = await opsApi.triggerReconciliation()
      const bankStatus = res.bankFeedStatus === 'NOT_CONFIGURED' || res.bankFeedStatus === 'not_configured'
        ? 'Bank feed is not configured.'
        : `Bank feed: ${res.bankFeedStatus}.`
      pushToast({ title: 'Reconciliation finished with partial coverage', description: `Job ${res.jobId} · ${res.matchedInvoices} invoices matched · ${bankStatus}`, variant: 'info' })
    } catch (error) {
      pushToast({ title: 'Reconciliation failed', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setReconciling(false)
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Operations overview"
        title="Dashboard"
        description="Revenue, approvals, inventory and service health across this workspace."
        action={
          <div className="flex gap-2">
            <Button variant="secondary" size="sm" icon={<RefreshCcw className="h-3.5 w-3.5" />} loading={reconciling} onClick={handleReconcile}>
              Run reconciliation
            </Button>
            <Button variant="primary" size="sm" icon={<Download className="h-3.5 w-3.5" />} loading={exporting} onClick={handleExport}>
              Export revenue (.xlsx)
            </Button>
          </div>
        }
      />

      {!metrics ? metricsError ? (
        <div className="flex flex-col items-start gap-3 border-y border-crimson-500/20 bg-crimson-50/50 px-4 py-5 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-3">
            <AlertCircle aria-hidden="true" className="mt-0.5 h-4 w-4 shrink-0 text-crimson-600" />
            <div>
              <p className="text-sm font-semibold text-ink-900">Dashboard data unavailable</p>
              <p className="mt-1 text-xs text-slate-600">{metricsError}</p>
            </div>
          </div>
          <Button variant="secondary" size="sm" onClick={() => void loadMetrics()}>Try again</Button>
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-x-6 gap-y-5 sm:grid-cols-2 lg:grid-cols-4" role="status" aria-label="Loading dashboard data" aria-busy="true">
          {Array.from({ length: 4 }).map((_, i) => (
            <div key={i} className="space-y-3 border-t border-ink-600/15 pt-3">
              <div className="h-3 w-2/5 animate-pulse rounded-sm bg-ink-600/10" />
              <div className="h-7 w-3/5 animate-pulse rounded-sm bg-ink-600/10" />
            </div>
          ))}
          <span className="sr-only">Loading dashboard data</span>
        </div>
      ) : (
        <>
          <div className="grid grid-cols-2 gap-x-4 gap-y-5 sm:gap-x-6 lg:grid-cols-4">
            <StatCard label="Revenue today" value={metrics.revenueToday.length ? metrics.revenueToday.map((value) => formatCurrency(value.amount, value.currency)).join(' · ') : 'No settled revenue'} />
            <StatCard label="Pending approvals" value={String(metrics.pendingApprovals)} delta="From order events" deltaTone="neutral" />
            <StatCard label="Low stock SKUs" value={metrics.lowStockCount == null ? 'N/A' : String(metrics.lowStockCount)} delta={metrics.lowStockCount == null ? 'Inventory source unavailable' : undefined} deltaTone="neutral" />
            <StatCard label="Active reservations" value={metrics.activeReservations == null ? 'N/A' : String(metrics.activeReservations)} delta={metrics.activeReservations == null ? 'Inventory source unavailable' : undefined} deltaTone="neutral" />
          </div>

          <div className="mt-5 grid grid-cols-1 gap-5 lg:grid-cols-3">
            <Card className="lg:col-span-2">
              <CardHeader title="Revenue by currency" subtitle={`Settled revenue · ${metrics.from} to ${metrics.to}`} />
              <div className="space-y-3 p-4">
                {Array.from(new Set(metrics.revenueTrend.map((point) => point.currency))).map((currency) => {
                  const data = metrics.revenueTrend.filter((point) => point.currency === currency)
                  return (
                    <div key={currency} className="h-52">
                      <p className="mb-1 text-xs font-semibold text-ink-700">{currency}</p>
                      <ResponsiveContainer width="100%" height="90%">
                        <LineChart data={data} margin={{ left: 8, right: 16, top: 8 }}>
                          <CartesianGrid strokeDasharray="3 3" stroke="#E7E9EC" vertical={false} />
                          <XAxis dataKey="date" tickFormatter={(d) => d.slice(5)} tick={{ fontSize: 11, fill: '#6C7686' }} axisLine={false} tickLine={false} />
                          <YAxis tick={{ fontSize: 11, fill: '#6C7686' }} axisLine={false} tickLine={false} tickFormatter={(value) => new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1 }).format(value)} width={54} />
                          <Tooltip
                            formatter={(value: number, name) => [name === 'revenue' ? formatCurrency(value, currency) : value, name === 'revenue' ? 'Net revenue' : 'Paid orders']}
                            contentStyle={{ borderRadius: 8, border: '1px solid #E7E9EC', fontSize: 12 }}
                          />
                          <Line type="monotone" dataKey="revenue" stroke="#1B7F6B" strokeWidth={2} dot={false} />
                        </LineChart>
                      </ResponsiveContainer>
                    </div>
                  )
                })}
                {metrics.revenueTrend.length === 0 && <p className="py-12 text-center text-sm text-slate-500">No paid order events in this date range.</p>}
              </div>
            </Card>

            <Card>
              <CardHeader title="Orders by status" subtitle="Saga lifecycle distribution" />
              <div className="h-72 px-2 pb-4 pt-2">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={metrics.ordersByStatus} layout="vertical" margin={{ left: 8, right: 24 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#E7E9EC" horizontal={false} />
                    <XAxis type="number" hide />
                    <YAxis
                      type="category"
                      dataKey="status"
                      width={112}
                      tick={{ fontSize: 11, fill: '#333F52' }}
                      axisLine={false}
                      tickLine={false}
                      tickFormatter={(s) => s.replace('_', ' ')}
                    />
                    <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E7E9EC', fontSize: 12 }} />
                    <Bar dataKey="count" fill="#1B7F6B" radius={[0, 4, 4, 0]} barSize={16} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Card>
          </div>

          <div className="mt-5 grid grid-cols-1 gap-5 lg:grid-cols-3">
            <Card className="lg:col-span-2 p-5">
              <div className="mb-4 flex items-center gap-2">
                <Activity className="h-4 w-4 text-trace-500" />
                <h3 className="font-display text-sm font-semibold text-ink-900">Observability snapshot</h3>
                <span className="ml-auto text-[11px] text-slate-500">Distributed tracing · last 24h</span>
              </div>
              <div className="grid grid-cols-3 gap-4">
                <div>
                  <p className="font-mono-num text-xl font-semibold text-ink-900">{metrics.tracesLast24h?.toLocaleString() ?? 'N/A'}</p>
                  <p className="text-xs text-slate-500">Traces recorded</p>
                </div>
                <div>
                  <p className="font-mono-num text-xl font-semibold text-ink-900">{metrics.p95LatencyMs == null ? 'N/A' : `${metrics.p95LatencyMs}ms`}</p>
                  <p className="text-xs text-slate-500">P95 gateway latency</p>
                </div>
                <div>
                  <p className="font-mono-num text-xl font-semibold text-ledger-600">N/A</p>
                  <p className="text-xs text-slate-500">Span completion rate</p>
                </div>
              </div>
              <button
                onClick={() => navigate('/orders')}
                className="mt-4 text-xs font-medium text-trace-600 hover:underline"
              >
                View traces on an order →
              </button>
            </Card>

            <Card className="p-5">
              <h3 className="mb-3 font-display text-sm font-semibold text-ink-900">Approvals queue</h3>
              <div className="space-y-2.5">
                {metrics.ordersByStatus
                  .filter((o) => o.status === 'PENDING_APPROVAL')
                  .map((o) => (
                    <div key={o.status} className="flex items-center justify-between rounded-md bg-paper-100/70 px-3 py-2.5">
                      <StatusBadge status={o.status} kind="order" />
                      <span className="font-mono-num text-xs text-ink-700">{o.count} orders</span>
                    </div>
                  ))}
                <Button variant="secondary" size="sm" className="w-full" onClick={() => navigate('/orders')}>
                  Review approvals
                </Button>
              </div>
            </Card>
          </div>
        </>
      )}
    </div>
  )
}
