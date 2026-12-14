import { useEffect, useRef, useState } from 'react'
import {
    Radio, Plus, Trash2, Zap, Activity, AlertTriangle,
    CheckCircle2, XCircle, Copy, ExternalLink, Send, Webhook,
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { extendedApi, WebhookDelivery, WebhookSubscription } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

type RealtimeEvent = { id: string; type: string; payload: string; ts: string }

const EVENT_TYPE_OPTIONS = [
    'order.status_changed', 'order.approved', 'order.cancelled',
    'inventory.low_stock', 'inventory.ttl_expiring',
    'payment.succeeded', 'payment.failed',
]

const EVENT_COLORS: Record<string, string> = {
    'order.status_changed': 'bg-trace-50 text-trace-500 border-trace-500/20',
    'order.approved': 'bg-ledger-50 text-ledger-600 border-ledger-500/20',
    'order.cancelled': 'bg-crimson-50 text-crimson-500 border-crimson-500/20',
    'inventory.low_stock': 'bg-amber-50 text-amber-500 border-amber-500/20',
    'inventory.ttl_expiring': 'bg-amber-50 text-amber-600 border-amber-500/20',
    'payment.succeeded': 'bg-ledger-50 text-ledger-600 border-ledger-500/20',
    'payment.failed': 'bg-crimson-50 text-crimson-500 border-crimson-500/20',
}

export default function RealtimeHub() {
    const [webhooks, setWebhooks] = useState<WebhookSubscription[]>([])
    const [events, setEvents] = useState<RealtimeEvent[]>([])
    const [showCreate, setShowCreate] = useState(false)
    const [newUrl, setNewUrl] = useState('')
    const [oneTimeSecret, setOneTimeSecret] = useState<string | null>(null)
    const [historyWebhook, setHistoryWebhook] = useState<WebhookSubscription | null>(null)
    const [deliveryHistory, setDeliveryHistory] = useState<WebhookDelivery[]>([])
    const [historyLoading, setHistoryLoading] = useState(false)
    const [selectedTypes, setSelectedTypes] = useState<string[]>(['order.status_changed'])
    const [creating, setCreating] = useState(false)
    const [testingId, setTestingId] = useState<string | null>(null)
    const [deletingId, setDeletingId] = useState<string | null>(null)
    const [liveMode, setLiveMode] = useState(true)
    const [snapshotError, setSnapshotError] = useState<string | null>(null)
    const eventsRef = useRef<HTMLDivElement>(null)
    const { pushToast } = useUIStore()

    useEffect(() => {
        let mounted = true
        extendedApi.listWebhooks()
            .then(items => { if (mounted) setWebhooks(items) })
            .catch(error => pushToast({
                title: 'Webhooks unavailable',
                description: error instanceof Error ? error.message : 'Could not load webhook subscriptions.',
                variant: 'error',
            }))
        return () => { mounted = false }
    }, [pushToast])

    // Simulate live event stream
    useEffect(() => {
        if (!liveMode) return
        const poll = async () => {
            try {
                const snap = await extendedApi.realtimeSnapshot()
                setSnapshotError(null)
                const snapshotEvents = snap.map(e => ({ ...e, id: `${e.type}-${e.ts}` }))
                setEvents(prev => {
                    const unique = new Map([...snapshotEvents, ...prev].map(event => [event.id, event]))
                    return [...unique.values()].slice(0, 40)
                })
                if (eventsRef.current) eventsRef.current.scrollTop = 0
            } catch (error) {
                setSnapshotError(error instanceof Error ? error.message : 'Could not load the event snapshot.')
            }
        }
        poll()
        const t = setInterval(poll, 3500)
        return () => clearInterval(t)
    }, [liveMode])

    async function handleCreate() {
        if (!newUrl) return
        setCreating(true)
        try {
            const created = await extendedApi.createWebhook({ url: newUrl, eventTypes: selectedTypes })
            const { secret, ...subscription } = created
            setWebhooks(prev => [subscription, ...prev])
            setOneTimeSecret(secret ?? null)
            pushToast({ title: 'Webhook registered', description: subscription.url, variant: 'success' })
            setShowCreate(false); setNewUrl('')
        } catch (error) {
            pushToast({ title: 'Webhook was not created', description: error instanceof Error ? error.message : 'Check the URL and selected events, then retry.', variant: 'error' })
        } finally {
            setCreating(false)
        }
    }

    async function handleTest(id: string) {
        setTestingId(id)
        try {
            const res = await extendedApi.testWebhook(id)
            pushToast({ title: res.delivered ? 'Test payload delivered' : 'Delivery failed', description: `HTTP ${res.statusCode} · ${res.durationMs}ms`, variant: res.delivered ? 'success' : 'error' })
        } catch (error) {
            pushToast({ title: 'Webhook test failed', description: error instanceof Error ? error.message : 'The test delivery could not be completed.', variant: 'error' })
        } finally {
            setTestingId(null)
        }
    }

    async function handleDelete(id: string) {
        setDeletingId(id)
        try {
            await extendedApi.deleteWebhook(id)
            setWebhooks(prev => prev.filter(w => w.id !== id))
            pushToast({ title: 'Webhook revoked', description: 'Subscription disabled', variant: 'info' })
        } catch (error) {
            pushToast({ title: 'Webhook was not revoked', description: error instanceof Error ? error.message : 'The subscription could not be disabled.', variant: 'error' })
        } finally {
            setDeletingId(null)
        }
    }

    async function handleHistory(webhook: WebhookSubscription) {
        setHistoryWebhook(webhook)
        setHistoryLoading(true)
        try {
            setDeliveryHistory(await extendedApi.listWebhookDeliveries(webhook.id))
        } catch (error) {
            setHistoryWebhook(null)
            pushToast({ title: 'Delivery history unavailable', description: error instanceof Error ? error.message : 'Could not load delivery history.', variant: 'error' })
        } finally {
            setHistoryLoading(false)
        }
    }

    function toggleType(t: string) {
        setSelectedTypes(prev => prev.includes(t) ? prev.filter(x => x !== t) : [...prev, t])
    }

    return (
        <div>
            <PageHeader
                eyebrow="Realtime operations"
                title="Real-Time Hub"
                description="WebSocket event stream, SSE fallback, and outbound webhook subscriptions with HMAC-SHA256 signing."
                action={
                    <Button variant="primary" size="sm" icon={<Plus className="h-3.5 w-3.5" />} onClick={() => setShowCreate(true)}>
                        Register webhook
                    </Button>
                }
            />

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
                {/* Live Event Stream */}
                <Card>
                    <CardHeader
                        title="Live Event Stream"
                        subtitle="WebSocket · tenant-scoped, auth-gated"
                        action={
                            <div className="flex items-center gap-2">
                                <span className={clsx('h-2 w-2 rounded-full', liveMode ? 'bg-ledger-500 animate-pulse' : 'bg-slate-400')} />
                                <span className="text-[11px] text-slate-500">{liveMode ? 'Live' : 'Paused'}</span>
                                <Button variant="ghost" size="sm" onClick={() => setLiveMode(p => !p)}>
                                    {liveMode ? 'Pause' : 'Resume'}
                                </Button>
                            </div>
                        }
                    />
                    <div ref={eventsRef} className="h-80 overflow-y-auto p-3 space-y-2 font-mono text-xs">
                        {events.length === 0 && (
                            <div className="flex h-full items-center justify-center text-slate-400">
                                <Activity className="mr-2 h-4 w-4" /> {snapshotError ?? 'Waiting for events…'}
                            </div>
                        )}
                        {events.map((e, i) => (
                            <div
                                key={`${e.id}-${i}`}
                                className={clsx(
                                    'flex items-start gap-2 rounded-md border px-3 py-2 transition-all',
                                    EVENT_COLORS[e.type] ?? 'bg-paper-100 text-ink-800 border-ink-600/10'
                                )}
                            >
                                <Zap className="mt-0.5 h-3 w-3 shrink-0" />
                                <div className="min-w-0 flex-1">
                                    <div className="font-semibold">{e.type}</div>
                                    <div className="truncate text-[10px] opacity-80">{e.payload}</div>
                                </div>
                                <div className="shrink-0 text-[10px] opacity-60">{new Date(e.ts).toLocaleTimeString()}</div>
                            </div>
                        ))}
                    </div>
                </Card>

                {/* REST snapshot and SignalR contract */}
                <Card>
                    <CardHeader
                        title="Realtime Delivery"
                        subtitle="Authenticated SignalR with persisted HTTP snapshot"
                    />
                    <div className="p-4 space-y-3">
                        <div className="rounded-md bg-ink-900 p-4 font-mono text-xs text-ledger-500 space-y-2">
                            <div>GET /api/v1/notifications/realtime</div>
                            <div>GET /api/v1/notifications/unread-count</div>
                            <div>SignalR /hubs/notifications</div>
                            <div className="text-paper-100/40">Authorization: Bearer &lt;access token&gt;</div>
                        </div>
                        <div className="rounded-md border border-ink-600/10 bg-paper-100/50 px-3 py-2.5 text-xs text-slate-600">
                            <strong className="text-ink-800">Access:</strong> The backend checks <code>notification:read</code> and joins connections using signed tenant and user claims. Explicit <code>recipientUserId</code> events go to that user; current events without a recipient stay tenant-scoped.
                        </div>
                    </div>
                </Card>
            </div>

            {/* Webhook Subscriptions Table */}
            <Card className="mt-5">
                <CardHeader
                    title="Webhook Subscriptions"
                    subtitle={`${webhooks.length} active subscriptions · Port 8087`}
                    action={
                        <Button variant="secondary" size="sm" icon={<Plus className="h-3.5 w-3.5" />} onClick={() => setShowCreate(true)}>
                            Add webhook
                        </Button>
                    }
                />
                <div className="overflow-x-auto">
                    <table className="w-full text-sm">
                        <thead>
                            <tr className="border-b border-ink-600/8">
                                {['Endpoint URL', 'Event types', 'Delivery health', 'Last delivery', 'Status', ''].map(h => (
                                    <th key={h} className="px-5 py-3 text-left text-[11px] font-semibold uppercase tracking-wider text-slate-500">{h}</th>
                                ))}
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-ink-600/5">
                            {webhooks.map(wh => (
                                <tr key={wh.id} className="hover:bg-paper-100/50 transition-colors">
                                    <td className="px-5 py-3">
                                        <div className="flex items-center gap-1.5">
                                            <Webhook className="h-3.5 w-3.5 text-slate-400" />
                                            <span className="max-w-[200px] truncate font-mono text-[11px] text-ink-800">{wh.url}</span>
                                            <button onClick={() => { navigator.clipboard.writeText(wh.url); pushToast({ title: 'Copied', description: wh.url, variant: 'success' }) }}>
                                                <Copy className="h-3 w-3 text-slate-400 hover:text-ink-700" />
                                            </button>
                                        </div>
                                    </td>
                                    <td className="px-5 py-3">
                                        <div className="flex flex-wrap gap-1">
                                            {wh.eventTypes.map(t => (
                                                <span key={t} className="rounded bg-paper-100 px-1.5 py-0.5 text-[10px] font-medium text-ink-700">{t}</span>
                                            ))}
                                        </div>
                                    </td>
                                    <td className="px-5 py-3">
                                        <div className="flex items-center gap-2">
                                            <div className="h-1.5 w-20 rounded-full bg-paper-100">
                                                <div
                                                    className={clsx('h-full rounded-full', wh.successRate >= 90 ? 'bg-ledger-500' : wh.successRate >= 50 ? 'bg-amber-500' : 'bg-crimson-500')}
                                                    style={{ width: `${wh.successRate}%` }}
                                                />
                                            </div>
                                            <span className="text-xs font-medium text-ink-700">{wh.successRate}%</span>
                                        </div>
                                    </td>
                                    <td className="px-5 py-3 text-xs text-slate-500">
                                        {wh.lastDeliveryAt ? new Date(wh.lastDeliveryAt).toLocaleString() : '—'}
                                    </td>
                                    <td className="px-5 py-3">
                                        <span className={clsx(
                                            'inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium',
                                            wh.status === 'active' ? 'bg-ledger-50 text-ledger-600' :
                                                wh.status === 'failing' ? 'bg-crimson-50 text-crimson-500' : 'bg-paper-100 text-slate-500'
                                        )}>
                                            {wh.status === 'active' ? <CheckCircle2 className="h-3 w-3" /> : wh.status === 'failing' ? <AlertTriangle className="h-3 w-3" /> : <XCircle className="h-3 w-3" />}
                                            {wh.status}
                                        </span>
                                    </td>
                                    <td className="px-5 py-3">
                                        <div className="flex items-center gap-1.5">
                                            <Button variant="ghost" size="sm" icon={<Activity className="h-3.5 w-3.5" />} onClick={() => handleHistory(wh)}>History</Button>
                                            <Button variant="ghost" size="sm" icon={<Send className="h-3.5 w-3.5" />} loading={testingId === wh.id} onClick={() => handleTest(wh.id)}>Test</Button>
                                            <Button variant="ghost" size="sm" icon={<ExternalLink className="h-3.5 w-3.5" />} onClick={() => window.open(wh.url, '_blank')}>Open</Button>
                                            <Button variant="ghost" size="sm" icon={<Trash2 className="h-3.5 w-3.5 text-crimson-500" />} loading={deletingId === wh.id} onClick={() => handleDelete(wh.id)} />
                                        </div>
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            </Card>

            {/* Create Webhook Modal */}
            {showCreate && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-lg rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <div className="mb-5 flex items-center gap-2">
                            <div className="flex h-8 w-8 items-center justify-center rounded-md bg-ledger-50">
                                <Radio className="h-4 w-4 text-ledger-600" />
                            </div>
                            <div>
                                <h3 className="font-display text-[15px] font-semibold text-ink-900">Register Webhook</h3>
                                <p className="text-xs text-slate-500">Payload will be signed with HMAC-SHA256</p>
                            </div>
                        </div>
                        <div className="space-y-4">
                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Endpoint URL</label>
                                <input
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    placeholder="https://your-app.io/webhooks/bizledger"
                                    value={newUrl}
                                    onChange={e => setNewUrl(e.target.value)}
                                />
                            </div>
                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Event types</label>
                                <div className="flex flex-wrap gap-2">
                                    {EVENT_TYPE_OPTIONS.map(t => (
                                        <button
                                            key={t}
                                            onClick={() => toggleType(t)}
                                            className={clsx(
                                                'rounded-full border px-2.5 py-1 text-[11px] font-medium transition-colors',
                                                selectedTypes.includes(t)
                                                    ? 'border-ledger-500/30 bg-ledger-50 text-ledger-600'
                                                    : 'border-ink-600/15 bg-white text-slate-600 hover:bg-paper-100'
                                            )}
                                        >
                                            {t}
                                        </button>
                                    ))}
                                </div>
                            </div>
                        </div>
                        <div className="mt-5 flex justify-end gap-2">
                            <Button variant="secondary" onClick={() => setShowCreate(false)}>Cancel</Button>
                            <Button variant="primary" loading={creating} onClick={handleCreate} disabled={!newUrl || selectedTypes.length === 0}>
                                Create webhook
                            </Button>
                        </div>
                    </div>
                </div>
            )}

            {oneTimeSecret && (
                <div className="fixed inset-0 z-[60] flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-lg rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <h3 className="font-display text-[15px] font-semibold text-ink-900">Save your signing secret</h3>
                        <p className="mt-2 text-sm text-slate-600">This secret is shown once. Store it securely to verify <code>X-BizLedger-Signature</code> deliveries.</p>
                        <code className="mt-4 block break-all rounded-md bg-ink-900 p-3 text-xs text-ledger-500">{oneTimeSecret}</code>
                        <div className="mt-5 flex justify-end gap-2">
                            <Button variant="secondary" onClick={async () => {
                                try {
                                    await navigator.clipboard.writeText(oneTimeSecret)
                                    pushToast({ title: 'Signing secret copied', description: 'Store it in your secret manager.', variant: 'success' })
                                } catch {
                                    pushToast({ title: 'Copy unavailable', description: 'Select and copy the secret manually.', variant: 'error' })
                                }
                            }}>Copy secret</Button>
                            <Button variant="primary" onClick={() => setOneTimeSecret(null)}>Done</Button>
                        </div>
                    </div>
                </div>
            )}

            {historyWebhook && (
                <div className="fixed inset-0 z-[60] flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-3xl rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <div className="flex items-start justify-between gap-4">
                            <div>
                                <h3 className="font-display text-[15px] font-semibold text-ink-900">Delivery history</h3>
                                <p className="mt-1 truncate text-xs text-slate-500">{historyWebhook.url}</p>
                            </div>
                            <Button variant="secondary" size="sm" onClick={() => setHistoryWebhook(null)}>Close</Button>
                        </div>
                        <div className="mt-4 max-h-[55vh] overflow-auto rounded-md border border-ink-600/10">
                            {historyLoading ? (
                                <div className="p-6 text-center text-sm text-slate-500">Loading deliveries…</div>
                            ) : deliveryHistory.length === 0 ? (
                                <div className="p-6 text-center text-sm text-slate-500">No deliveries have been recorded.</div>
                            ) : (
                                <table className="w-full text-left text-xs">
                                    <thead className="sticky top-0 bg-paper-100 text-[10px] uppercase text-slate-500">
                                        <tr><th className="px-3 py-2">Event</th><th className="px-3 py-2">Status</th><th className="px-3 py-2">HTTP</th><th className="px-3 py-2">Attempts</th><th className="px-3 py-2">When</th></tr>
                                    </thead>
                                    <tbody className="divide-y divide-ink-600/5">
                                        {deliveryHistory.map(delivery => (
                                            <tr key={delivery.id}>
                                                <td className="px-3 py-2"><div className="font-medium text-ink-800">{delivery.eventType}{delivery.isTest ? ' · test' : ''}</div><div className="font-mono text-[10px] text-slate-400">{delivery.eventId}</div></td>
                                                <td className="px-3 py-2">{delivery.status}</td>
                                                <td className="px-3 py-2">{delivery.httpStatus ?? '—'}</td>
                                                <td className="px-3 py-2">{delivery.attemptCount}</td>
                                                <td className="px-3 py-2">{new Date(delivery.updatedAt).toLocaleString()}{delivery.failureReason && <div className="text-crimson-500">{delivery.failureReason}</div>}</td>
                                            </tr>
                                        ))}
                                    </tbody>
                                </table>
                            )}
                        </div>
                    </div>
                </div>
            )}
        </div>
    )
}
