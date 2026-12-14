import { useEffect, useState } from 'react'
import {
    Scale, FileOutput, Trash2, Database, ShieldAlert,
    Download, Play, Plus, Check, RefreshCw,
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { extendedApi, CdcSubscription, ComplianceErasureRequest } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

type DsarExport = {
    subjectId: string
    status: string
    includedServices: string[]
    missingServices: string[]
    downloadUrl: string
}

export default function Compliance() {
    const [cdcList, setCdcList] = useState<CdcSubscription[]>([])
    const [dsarSubject, setDsarSubject] = useState('')
    const [dsarExports, setDsarExports] = useState<DsarExport[]>([])
    const [erasureSubject, setErasureSubject] = useState('')
    const [erasureResults, setErasureResults] = useState<ComplianceErasureRequest[]>([])
    const [submittingDsar, setSubmittingDsar] = useState(false)
    const [submittingErasure, setSubmittingErasure] = useState(false)
    const [refreshingErasureId, setRefreshingErasureId] = useState<string | null>(null)
    const [siemExporting, setSiemExporting] = useState(false)

    // CDC Add modal
    const [showAddCdc, setShowAddCdc] = useState(false)
    const [cdcUrl, setCdcUrl] = useState('')
    const [cdcTables, setCdcTables] = useState<string[]>(['orders'])
    const [addingCdc, setAddingCdc] = useState(false)

    const { pushToast } = useUIStore()

    useEffect(() => {
        void extendedApi.listCdcSubscriptions().then(setCdcList).catch(error => {
            pushToast({ title: 'CDC subscriptions unavailable', description: error instanceof Error ? error.message : 'Could not load subscriptions.', variant: 'error' })
        })
        void extendedApi.listErasureRequests().then(setErasureResults).catch(error => {
            pushToast({ title: 'Erasure history unavailable', description: error instanceof Error ? error.message : 'Could not load erasure requests.', variant: 'error' })
        })
    }, [pushToast])

    async function handleDsarSubmit(e: React.FormEvent) {
        e.preventDefault()
        if (!dsarSubject) return
        setSubmittingDsar(true)
        try {
            const res = await extendedApi.requestDataExport(dsarSubject)
            setDsarExports(prev => [{
                subjectId: dsarSubject,
                status: res.status,
                includedServices: res.includedServices,
                missingServices: res.missingServices,
                downloadUrl: res.downloadUrl,
            }, ...prev])
            setDsarSubject('')
            pushToast({
                title: res.missingServices.length ? 'Partial data export ready' : 'Data export ready',
                description: `Included: ${res.includedServices.join(', ') || 'none'} · Pending: ${res.missingServices.join(', ') || 'none'}`,
                variant: res.missingServices.length ? 'info' : 'success',
            })
        } catch (error) {
            pushToast({ title: 'Data export failed', description: error instanceof Error ? error.message : 'The export could not be created.', variant: 'error' })
        } finally {
            setSubmittingDsar(false)
        }
    }

    async function handleErasureSubmit(e: React.FormEvent) {
        e.preventDefault()
        if (!erasureSubject) return
        if (!confirm('This redacts the Identity profile, disables sign-in, revokes sessions and API keys, and creates a downstream erasure request. Other services remain pending until they process it. Continue?')) return

        setSubmittingErasure(true)
        try {
            const res = await extendedApi.requestErasure(erasureSubject)
            setErasureResults(prev => [res, ...prev.filter(existing => existing.requestId !== res.requestId)])
            setErasureSubject('')
            pushToast({
                title: res.status === 'PARTIAL' || res.status === 'MOCK_PARTIAL' ? 'Erasure request recorded; processing is partial' : 'Erasure request updated',
                description: `Identity processed. Pending: ${res.pendingServices.join(', ') || 'none'}`,
                variant: res.pendingServices.length ? 'info' : 'success',
            })
        } catch (error) {
            pushToast({ title: 'Erasure request failed', description: error instanceof Error ? error.message : 'The request could not be processed.', variant: 'error' })
        } finally {
            setSubmittingErasure(false)
        }
    }

    async function refreshErasureRequest(requestId: string) {
        setRefreshingErasureId(requestId)
        try {
            const updated = await extendedApi.getErasureRequest(requestId)
            setErasureResults(prev => prev.map(request => request.requestId === requestId ? updated : request))
        } catch (error) {
            pushToast({ title: 'Erasure status unavailable', description: error instanceof Error ? error.message : 'Could not load the request status.', variant: 'error' })
        } finally {
            setRefreshingErasureId(null)
        }
    }

    async function handleSiemExport() {
        setSiemExporting(true)
        await extendedApi.exportAuditSiem()
        setSiemExporting(false)
        pushToast({ title: 'NDJSON SIEM Export Ready', description: 'Tenant-scoped audit history was downloaded.', variant: 'success' })
    }

    async function handleAddCdc() {
        if (!cdcUrl) return
        setAddingCdc(true)
        const res = await extendedApi.createCdcSubscription({ endpoint: cdcUrl, tables: cdcTables })
        setCdcList(prev => [...prev, res])
        setAddingCdc(false)
        setShowAddCdc(false)
        setCdcUrl('')
        pushToast({ title: 'Debezium-style CDC Active', description: `Subscribed to ${cdcTables.length} tables`, variant: 'success' })
    }

    function toggleTable(t: string) {
        setCdcTables(prev => prev.includes(t) ? prev.filter(x => x !== t) : [...prev, t])
    }

    return (
        <div>
            <PageHeader
                eyebrow="Privacy and compliance"
                title="Compliance & Governance"
                description="Tenant-scoped data export and erasure requests, audit export, and change-data-capture subscriptions."
            />

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
                {/* DSAR Requests */}
                <Card className="p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <Scale className="h-4.5 w-4.5 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">GDPR DSAR Exports</h3>
                        <span className="ml-auto text-[11px] text-slate-400">Identity snapshot · partial coverage</span>
                    </div>

                    <form onSubmit={handleDsarSubmit} className="space-y-3">
                        <div className="grid grid-cols-1 gap-3">
                            <div>
                                <input
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    placeholder="Subject UUID"
                                    value={dsarSubject}
                                    required
                                    onChange={e => setDsarSubject(e.target.value)}
                                />
                            </div>
                        </div>
                        <Button variant="primary" size="sm" type="submit" loading={submittingDsar} className="w-full">
                            Export available subject data
                        </Button>
                    </form>

                    {/* DSAR Jobs List */}
                    {dsarExports.length > 0 && (
                        <div className="mt-4 space-y-2 border-t border-ink-600/5 pt-4">
                            <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Recent exports</span>
                            <div className="max-h-40 overflow-y-auto space-y-1.5 pr-2">
                                {dsarExports.map((job, index) => (
                                    <div key={`${job.subjectId}-${index}`} className="flex items-center justify-between rounded-md bg-paper-100/50 p-2.5 text-xs">
                                        <div className="min-w-0 flex-1">
                                            <p className="truncate font-mono font-medium text-ink-900">{job.subjectId}</p>
                                            <p className="text-[10px] text-slate-500">{job.status} · Included: {job.includedServices.join(', ') || 'none'}</p>
                                            {job.missingServices.length > 0 && <p className="text-[10px] text-amber-700">Pending: {job.missingServices.join(', ')}</p>}
                                        </div>
                                        <div>
                                            <a href={job.downloadUrl} download={`subject-export-${index + 1}.json`}
                                                className="inline-flex items-center gap-1 font-semibold text-ledger-600 hover:underline">
                                                <Download className="h-3.5 w-3.5" />
                                                <span>Download available data</span>
                                            </a>
                                        </div>
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}
                </Card>

                {/* Right to be Forgotten */}
                <Card className="p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <Trash2 className="h-4.5 w-4.5 text-crimson-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Right to be Forgotten</h3>
                        <span className="ml-auto text-[11px] text-slate-400">Tracked request · tenant scoped</span>
                    </div>

                    <form onSubmit={handleErasureSubmit} className="space-y-3">
                        <div className="rounded-md border border-crimson-500/20 bg-crimson-50/40 p-3 text-xs text-crimson-700">
                            <ShieldAlert className="mb-1 h-4.5 w-4.5 shrink-0" />
                            <strong>Current behavior:</strong> Identity redacts the profile, disables sign-in, revokes sessions and API keys, then records a durable request for downstream services. Financial records are retained until a tenant-approved retention policy is applied.
                        </div>
                        <div className="flex gap-2">
                            <input
                                className="flex-1 rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                placeholder="Subject UUID to erase"
                                value={erasureSubject}
                                required
                                onChange={e => setErasureSubject(e.target.value)}
                            />
                            <Button variant="danger" size="sm" type="submit" loading={submittingErasure}>
                                Submit erasure request
                            </Button>
                        </div>
                    </form>

                    {/* Purge Records */}
                    {erasureResults.length > 0 && (
                        <div className="mt-4 space-y-2 border-t border-ink-600/5 pt-4">
                            <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Erasure request status</span>
                            <div className="max-h-40 overflow-y-auto space-y-1.5 pr-2">
                                {erasureResults.map(r => (
                                    <div key={r.requestId} className="rounded-md bg-paper-100/50 p-2.5 text-xs text-ink-800">
                                        <div className="flex justify-between font-mono text-[10px] text-slate-500 mb-1">
                                            <span>{r.subjectId}</span>
                                            <span>{r.status} · {new Date(r.requestedAt).toLocaleString()}</span>
                                        </div>
                                        <p className="mb-1 break-all font-mono text-[10px] text-slate-500">Request ID: {r.requestId}</p>
                                        <div className="flex flex-wrap gap-2 text-[11px]">
                                            <span className="text-ledger-600 font-medium">✓ Processed: {r.processedServices.join(', ')}</span>
                                            <span className="text-amber-600 font-medium">⚠ Pending: {r.pendingServices.join(', ')}</span>
                                        </div>
                                        <p className="text-[10px] text-slate-500 mt-0.5">{r.reason}</p>
                                        <Button variant="ghost" size="sm" className="mt-1 h-7 px-2 text-[10px]"
                                            loading={refreshingErasureId === r.requestId}
                                            icon={<RefreshCw className="h-3 w-3" />}
                                            onClick={() => void refreshErasureRequest(r.requestId)}>
                                            Refresh status
                                        </Button>
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}
                </Card>
            </div>

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-3 mt-5">
                {/* SIEM Stream */}
                <Card className="p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <FileOutput className="h-4.5 w-4.5 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">SIEM Audit Logging</h3>
                    </div>
                    <p className="text-xs text-slate-500 mb-4">Export raw operations history stream as NDJSON format optimized for third-party tools like Splunk or ELK.</p>

                    <div className="space-y-4">
                        <p className="text-xs text-slate-500">Downloads audit events for the signed-in tenant as newline-delimited JSON.</p>
                        <Button
                            variant="primary"
                            size="sm"
                            className="w-full"
                            loading={siemExporting}
                            icon={<Play className="h-3.5 w-3.5" />}
                            onClick={handleSiemExport}
                        >
                            Download NDJSON Audit Stream
                        </Button>
                    </div>
                </Card>

                {/* Change Data Capture (Debezium-style CDC) */}
                <Card className="lg:col-span-2 p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <Database className="h-4.5 w-4.5 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">CDC (Change Data Capture) Subscriptions</h3>
                        <Button
                            variant="secondary"
                            size="sm"
                            icon={<Plus className="h-3.5 w-3.5" />}
                            className="ml-auto"
                            onClick={() => setShowAddCdc(true)}
                        >
                            Add Subscription
                        </Button>
                    </div>

                    <div className="overflow-x-auto">
                        <table className="w-full text-xs">
                            <thead>
                                <tr className="border-b border-ink-600/8 text-slate-400">
                                    <th className="pb-2 text-left font-semibold uppercase tracking-wider">Receiver Endpoint</th>
                                    <th className="pb-2 text-left font-semibold uppercase tracking-wider">Tables Sync</th>
                                    <th className="pb-2 text-left font-semibold uppercase tracking-wider">Last Transaction</th>
                                    <th className="pb-2 text-left font-semibold uppercase tracking-wider">State</th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-ink-600/5">
                                {cdcList.map(cdc => (
                                    <tr key={cdc.id} className="hover:bg-paper-100/50">
                                        <td className="py-3 font-mono text-[11px] text-ink-800">{cdc.endpoint}</td>
                                        <td className="py-3">
                                            <div className="flex flex-wrap gap-1">
                                                {cdc.tables.map(t => (
                                                    <span key={t} className="rounded bg-paper-100 px-1.5 py-0.5 text-[10px] text-slate-600 font-medium">{t}</span>
                                                ))}
                                            </div>
                                        </td>
                                        <td className="py-3 text-slate-500">
                                            {cdc.lastSyncAt ? new Date(cdc.lastSyncAt).toLocaleTimeString() : 'Pending connection'}
                                        </td>
                                        <td className="py-3">
                                            <span className={clsx(
                                                'inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-medium',
                                                cdc.status === 'active' ? 'bg-ledger-550 bg-ledger-50 text-ledger-600' : 'bg-crimson-50 text-crimson-500'
                                            )}>
                                                <div className={clsx('h-1.5 w-1.5 rounded-full', cdc.status === 'active' ? 'bg-ledger-500' : 'bg-crimson-500')} />
                                                {cdc.status}
                                            </span>
                                        </td>
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </Card>
            </div>

            {/* Add CDC Subscription Modal */}
            {showAddCdc && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-md rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <h3 className="mb-4 font-display text-[15px] font-semibold text-ink-900">Add CDC Subscription</h3>
                        <div className="space-y-4">
                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Endpoint Receiver URL</label>
                                <input
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    placeholder="https://datasync.corp.net/debezium/source"
                                    value={cdcUrl}
                                    required
                                    onChange={e => setCdcUrl(e.target.value)}
                                />
                            </div>

                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Select Tables (PostgreSQL Sync)</label>
                                <div className="grid grid-cols-2 gap-2">
                                    {['products', 'inventory', 'orders', 'order_items', 'payments', 'invoices'].map(tbl => (
                                        <button
                                            key={tbl}
                                            type="button"
                                            onClick={() => toggleTable(tbl)}
                                            className={clsx(
                                                'flex items-center gap-2 rounded-md border p-2 text-left text-xs transition-colors',
                                                cdcTables.includes(tbl)
                                                    ? 'border-trace-500 bg-trace-50/50 text-trace-700'
                                                    : 'border-ink-600/10 hover:bg-paper-100 text-slate-600'
                                            )}
                                        >
                                            <div className={clsx(
                                                'flex h-4 w-4 items-center justify-center rounded border',
                                                cdcTables.includes(tbl) ? 'border-trace-500 bg-trace-500 text-white' : 'border-ink-600/20 bg-white'
                                            )}>
                                                {cdcTables.includes(tbl) && <Check className="h-3 w-3" />}
                                            </div>
                                            <span className="font-mono text-[11px]">{tbl}</span>
                                        </button>
                                    ))}
                                </div>
                            </div>
                        </div>

                        <div className="mt-5 flex justify-end gap-2">
                            <Button variant="secondary" onClick={() => setShowAddCdc(false)}>Cancel</Button>
                            <Button variant="primary" loading={addingCdc} onClick={handleAddCdc} disabled={!cdcUrl || cdcTables.length === 0}>
                                Start CDC stream
                            </Button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    )
}
