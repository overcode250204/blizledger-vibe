import { useEffect, useState } from 'react'
import {
    CheckCircle2, AlertTriangle, XCircle,
    Flag, ToggleLeft, ToggleRight, Edit2,
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader, StatCard } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { extendedApi, FeatureFlag, ServiceHealth } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

export default function PlatformHealth() {
    const [health, setHealth] = useState<{ ready: boolean; services: ServiceHealth[] } | null>(null)
    const [liveness, setLiveness] = useState<boolean | null>(null)
    const [flags, setFlags] = useState<FeatureFlag[]>([])
    const [rateLimit, setRateLimit] = useState<{ tenantId: string; limit: number; remaining: number | null; resetAt: string | null; refillPerSecond: number; enforcement: string } | null>(null)
    const [editFlag, setEditFlag] = useState<FeatureFlag | null>(null)
    const [editPct, setEditPct] = useState(0)
    const [saving, setSaving] = useState(false)
    const { pushToast } = useUIStore()

    useEffect(() => {
        extendedApi.healthLiveness().then(r => setLiveness(r.alive))
        extendedApi.healthReadiness().then(setHealth)
        extendedApi.listFeatureFlags().then(setFlags)
        extendedApi.getRateLimit().then(setRateLimit)
    }, [])

    async function handleToggleFlag(flag: FeatureFlag) {
        const newStatus = flag.status === 'kill_switched'
            ? 'active' as const
            : flag.status === 'active' ? 'inactive' as const : 'active' as const
        const updated = await extendedApi.updateFeatureFlag(flag.key, { status: newStatus })
        setFlags(prev => prev.map(f => f.key === flag.key ? updated : f))
        pushToast({ title: `Flag ${flag.key} → ${newStatus}`, description: '', variant: 'info' })
    }

    async function handleSaveFlag() {
        if (!editFlag) return
        setSaving(true)
        const updated = await extendedApi.updateFeatureFlag(editFlag.key, { rolloutPct: editPct })
        setFlags(prev => prev.map(f => f.key === editFlag.key ? updated : f))
        setSaving(false); setEditFlag(null)
        pushToast({ title: 'Flag updated', description: `${editFlag.key} → ${editPct}% rollout`, variant: 'success' })
    }

    const serviceIcon = (s: ServiceHealth['status']) =>
        s === 'up' ? <CheckCircle2 className="h-4 w-4 text-ledger-500" /> :
            s === 'degraded' ? <AlertTriangle className="h-4 w-4 text-amber-500" /> :
                <XCircle className="h-4 w-4 text-crimson-500" />

    const usedPct = rateLimit?.remaining == null ? null : ((rateLimit.limit - rateLimit.remaining) / rateLimit.limit) * 100

    return (
        <div>
            <PageHeader
                eyebrow="Platform health"
                title="Platform Health"
                description="Kubernetes health probes, distributed feature flag management, and tenant rate-limit monitoring."
            />

            {/* Health Cards */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4 mb-5">
                <StatCard
                    label="Liveness probe"
                    value={liveness === null ? '…' : liveness ? 'Alive' : 'Dead'}
                    delta="GET /health/liveness"
                    deltaTone={liveness ? 'success' : 'danger'}
                />
                <StatCard
                    label="Readiness probe"
                    value={health === null ? '…' : health.ready ? 'Ready' : 'Not ready'}
                    delta="GET /health/readiness"
                    deltaTone={health?.ready ? 'success' : 'danger'}
                />
                <StatCard
                    label="Rate limit (tenant)"
                    value={rateLimit ? `${rateLimit.limit.toLocaleString()} capacity` : '…'}
                    delta={rateLimit ? `${rateLimit.refillPerSecond} tokens / second` : ''}
                    deltaTone="success"
                />
                <StatCard
                    label="Enforcement"
                    value={rateLimit ? (rateLimit.enforcement === 'mock' ? 'Mock mode' : 'Redis') : '…'}
                    delta="Tenant scoped · shared across instances"
                    deltaTone="neutral"
                />
            </div>

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
                {/* Readiness Grid */}
                <Card>
                    <CardHeader title="Dependency Health" subtitle="Hard dependencies checked on every readiness probe" />
                    <div className="p-5 space-y-3">
                        {health?.services.map(s => (
                            <div key={s.name} className="flex items-center gap-3">
                                {serviceIcon(s.status)}
                                <div className="flex-1">
                                    <div className="flex items-center justify-between">
                                        <span className="text-sm font-medium text-ink-800">{s.name}</span>
                                        <span className="font-mono-num text-xs text-slate-500">{s.latencyMs}ms</span>
                                    </div>
                                    <div className="mt-1 h-1 rounded-full bg-paper-100">
                                        <div
                                            className={clsx('h-full rounded-full transition-all', s.status === 'up' ? 'bg-ledger-500' : s.status === 'degraded' ? 'bg-amber-500' : 'bg-crimson-500')}
                                            style={{ width: `${Math.min(100, (s.latencyMs / 200) * 100)}%` }}
                                        />
                                    </div>
                                </div>
                                <span className={clsx('text-[11px] font-medium capitalize rounded-full px-2 py-0.5',
                                    s.status === 'up' ? 'bg-ledger-50 text-ledger-600' :
                                        s.status === 'degraded' ? 'bg-amber-50 text-amber-600' : 'bg-crimson-50 text-crimson-500'
                                )}>{s.status}</span>
                            </div>
                        ))}
                        {!health && <div className="h-32 animate-pulse rounded-md bg-paper-100" />}
                    </div>

                    {/* Rate Limit gauge */}
                    {rateLimit && usedPct !== null && rateLimit.remaining !== null && rateLimit.resetAt && (
                        <div className="border-t border-ink-600/8 p-5">
                            <div className="mb-2 flex items-center justify-between">
                                <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">API quota (tn_bizledger)</span>
                                <span className="font-mono-num text-xs font-medium text-ink-700">{rateLimit.remaining.toLocaleString()} / {rateLimit.limit.toLocaleString()}</span>
                            </div>
                            <div className="h-3 w-full rounded-full bg-paper-100">
                                <div
                                    className={clsx('h-full rounded-full transition-all', usedPct > 70 ? 'bg-crimson-500' : usedPct > 40 ? 'bg-amber-500' : 'bg-ledger-500')}
                                    style={{ width: `${usedPct}%` }}
                                />
                            </div>
                            <p className="mt-1.5 text-[10px] text-slate-400">Remaining quota returned by the Gateway</p>
                        </div>
                    )}
                    {rateLimit && rateLimit.remaining === null && (
                        <div className="border-t border-ink-600/8 p-5 text-sm text-slate-500">
                            Remaining tokens are exposed on authenticated Gateway responses; this policy view reports the shared tenant limit.
                        </div>
                    )}
                </Card>

                {/* Feature Flags */}
                <Card>
                    <CardHeader title="Feature Flags" subtitle="Percentage rollout, tenant allow-list, and instant kill switch" action={
                        <div className="flex items-center gap-1 text-[11px] text-slate-400">
                            <Flag className="h-3.5 w-3.5" />
                            {flags.length} flags
                        </div>
                    } />
                    <div className="divide-y divide-ink-600/5">
                        {flags.map(flag => (
                            <div key={flag.key} className="flex items-start gap-3 px-5 py-3.5">
                                <button
                                    onClick={() => handleToggleFlag(flag)}
                                    className="mt-0.5 shrink-0"
                                    title={flag.status === 'kill_switched' ? 'Kill-switched — click to restore' : 'Toggle flag'}
                                >
                                    {flag.status === 'active'
                                        ? <ToggleRight className="h-5 w-5 text-ledger-500" />
                                        : flag.status === 'kill_switched'
                                            ? <ToggleLeft className="h-5 w-5 text-crimson-500" />
                                            : <ToggleLeft className="h-5 w-5 text-slate-400" />
                                    }
                                </button>
                                <div className="flex-1 min-w-0">
                                    <div className="flex items-center gap-2">
                                        <code className="text-[11px] font-mono font-semibold text-ink-800">{flag.key}</code>
                                        <span className={clsx('rounded-full px-1.5 py-0.5 text-[10px] font-medium',
                                            flag.status === 'active' ? 'bg-ledger-50 text-ledger-600' :
                                                flag.status === 'kill_switched' ? 'bg-crimson-50 text-crimson-500' : 'bg-paper-100 text-slate-500'
                                        )}>{flag.status}</span>
                                    </div>
                                    <p className="mt-0.5 truncate text-[11px] text-slate-500">{flag.description}</p>
                                    <div className="mt-1.5 flex items-center gap-2">
                                        <div className="h-1.5 w-20 rounded-full bg-paper-100 flex-shrink-0">
                                            <div className="h-full rounded-full bg-trace-500" style={{ width: `${flag.rolloutPct}%` }} />
                                        </div>
                                        <span className="text-[10px] text-slate-500">{flag.rolloutPct}% rollout</span>
                                        {flag.tenantOverrides.length > 0 && <span className="text-[10px] text-trace-500">+{flag.tenantOverrides.length} override</span>}
                                    </div>
                                </div>
                                <button
                                    onClick={() => { setEditFlag(flag); setEditPct(flag.rolloutPct) }}
                                    className="shrink-0 rounded p-1 hover:bg-paper-100 transition-colors"
                                >
                                    <Edit2 className="h-3.5 w-3.5 text-slate-400" />
                                </button>
                            </div>
                        ))}
                    </div>
                </Card>
            </div>

            {/* Edit Flag Modal */}
            {editFlag && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-sm rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <h3 className="mb-1 font-display text-[15px] font-semibold text-ink-900">Edit Feature Flag</h3>
                        <code className="mb-4 block text-xs text-trace-500">{editFlag.key}</code>
                        <div className="mb-4">
                            <label className="mb-2 flex items-center justify-between text-xs font-medium text-ink-800">
                                <span>Rollout percentage</span>
                                <span className="font-mono-num font-semibold text-trace-500">{editPct}%</span>
                            </label>
                            <input type="range" min={0} max={100} value={editPct} onChange={e => setEditPct(Number(e.target.value))} className="w-full accent-trace-500" />
                            <div className="flex justify-between text-[10px] text-slate-400 mt-1"><span>0%</span><span>50%</span><span>100%</span></div>
                        </div>
                        <div className="flex items-center justify-between text-xs text-slate-500 mb-4">
                            <span>Tenant overrides: {editFlag.tenantOverrides.join(', ') || 'None'}</span>
                        </div>
                        <div className="flex gap-2">
                            <Button variant="secondary" className="flex-1" onClick={() => setEditFlag(null)}>Cancel</Button>
                            <Button variant="primary" className="flex-1" loading={saving} onClick={handleSaveFlag}>Save</Button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    )
}
