import { useCallback, useEffect, useRef, useState } from 'react'
import {
    BrainCircuit, Search, BarChart3, RefreshCw, TrendingUp,
    TrendingDown, Minus, Loader2, PackageSearch, AlertCircle,
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader, StatCard } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { catalogApi, extendedApi, SearchAnalyticRow, SearchReindexResult } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer, CartesianGrid } from 'recharts'

export default function SearchIntelligence() {
    const [query, setQuery] = useState('')
    const [suggestions, setSuggestions] = useState<string[]>([])
    const [showSuggestions, setShowSuggestions] = useState(false)
    const [analytics, setAnalytics] = useState<SearchAnalyticRow[]>([])
    const [recommendations, setRecommendations] = useState<{ id: string; name: string; sku: string; price: number }[]>([])
    const [selectedProduct, setSelectedProduct] = useState('')
    const [reindexing, setReindexing] = useState(false)
    const [reindexResult, setReindexResult] = useState<SearchReindexResult | null>(null)
    const debounceRef = useRef<ReturnType<typeof setTimeout>>()
    const { pushToast } = useUIStore()

    useEffect(() => {
        extendedApi.searchAnalytics().then(setAnalytics)
        catalogApi.listProducts().then(products => setSelectedProduct(products[0]?.id ?? ''))
    }, [])

    useEffect(() => {
        if (!selectedProduct) {
            setRecommendations([])
            return
        }
        extendedApi.recommendations(selectedProduct).then(setRecommendations)
    }, [selectedProduct])

    const fetchSuggestions = useCallback(async (q: string) => {
        if (q.length < 2) { setSuggestions([]); return }
        const res = await extendedApi.autocomplete(q)
        setSuggestions(res)
        setShowSuggestions(true)
    }, [])

    function handleQueryChange(val: string) {
        setQuery(val)
        clearTimeout(debounceRef.current)
        debounceRef.current = setTimeout(() => fetchSuggestions(val), 150)
    }

    async function handleReindex(type: 'full' | 'incremental', resumeJobId?: string) {
        setReindexing(true)
        setReindexResult(null)
        try {
            const updateProgress = (job: SearchReindexResult) => setReindexResult(job)
            const result = resumeJobId
                ? await extendedApi.resumeReindex(resumeJobId, updateProgress)
                : await extendedApi.triggerReindex(type, updateProgress)
            setReindexResult(result)
            if (result.status === 'completed') {
                pushToast({
                    title: 'Reindex complete',
                    description: `${result.indexedCount.toLocaleString()} indexed from ${result.processedCount.toLocaleString()} products.`,
                    variant: 'success',
                })
            } else {
                pushToast({ title: 'Reindex paused after an error', description: result.lastError ?? 'Resume this job to continue.', variant: 'error' })
            }
        } catch (error) {
            const message = error instanceof Error ? error.message : 'Search index synchronization failed'
            pushToast({ title: 'Reindex failed', description: message, variant: 'error' })
        } finally {
            setReindexing(false)
        }
    }

    const totalHits = analytics.reduce((a, r) => a + r.hits, 0)
    const zeroResults = analytics.reduce((total, row) => total + (row.zeroResultHits ?? (row.results === 0 ? row.hits : 0)), 0)
    const ctrRows = analytics.filter(row => row.ctr !== null)
    const avgCtr = ctrRows.length ? ctrRows.reduce((total, row) => total + row.ctr!, 0) / ctrRows.length : null

    return (
        <div>
            <PageHeader
                eyebrow="Search intelligence"
                title="Search Intelligence"
                description="Elasticsearch autocomplete, ML-powered recommendations, search analytics, and reindex controls."
            />

            {/* Stat row */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3 mb-5">
                <StatCard label="Searches for top queries" value={totalHits.toLocaleString()} delta="Last 7 days · top 10" deltaTone="neutral" />
                <StatCard label="Zero-result searches" value={zeroResults.toLocaleString()} delta="Among top 10 queries" deltaTone={zeroResults > 0 ? 'danger' : 'success'} />
                <StatCard label="Avg click-through rate" value={avgCtr === null ? 'N/A' : `${avgCtr.toFixed(1)}%`} delta={avgCtr === null ? 'Click tracking is not enabled' : 'Across tracked queries'} deltaTone={avgCtr !== null && avgCtr >= 50 ? 'success' : 'neutral'} />
            </div>

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-2">
                {/* Autocomplete Demo */}
                <Card className="p-5">
                    <div className="mb-3 flex items-center gap-2">
                        <BrainCircuit className="h-4 w-4 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Live Autocomplete</h3>
                        <span className="ml-auto text-[11px] text-slate-400">ES completion suggester · &lt;50ms</span>
                    </div>
                    <div className="relative">
                        <div className="flex items-center gap-2 rounded-md border border-ink-600/15 px-3 py-2.5 focus-within:border-trace-500 focus-within:ring-2 focus-within:ring-trace-500/20 transition-all">
                            <Search className="h-4 w-4 text-slate-400" />
                            <input
                                className="flex-1 bg-transparent text-sm placeholder:text-slate-400 focus:outline-none"
                                placeholder="Type to search (try 'wi', 'off', 'mech')…"
                                value={query}
                                onChange={e => handleQueryChange(e.target.value)}
                                onFocus={() => suggestions.length > 0 && setShowSuggestions(true)}
                                onBlur={() => setTimeout(() => setShowSuggestions(false), 150)}
                            />
                        </div>
                        {showSuggestions && suggestions.length > 0 && (
                            <div className="absolute left-0 right-0 top-full z-10 mt-1 rounded-md border border-ink-600/10 bg-white shadow-pop">
                                {suggestions.map((s, i) => (
                                    <button
                                        key={i}
                                        className="flex w-full items-center gap-2 px-3 py-2.5 text-sm text-ink-800 hover:bg-paper-100/80 transition-colors"
                                        onMouseDown={() => { setQuery(s); setSuggestions([]); setShowSuggestions(false) }}
                                    >
                                        <Search className="h-3.5 w-3.5 text-slate-400" />
                                        <span dangerouslySetInnerHTML={{ __html: s.replace(query.toLowerCase(), `<strong>${query.toLowerCase()}</strong>`) }} />
                                    </button>
                                ))}
                            </div>
                        )}
                    </div>
                    {query.length >= 2 && suggestions.length === 0 && (
                        <p className="mt-2 text-xs text-crimson-500">No suggestions — zero-result query (needs content gap review)</p>
                    )}
                    <p className="mt-3 text-[11px] text-slate-400">Powered by Elasticsearch <code className="bg-paper-100 px-1 rounded">completion</code> field type. Results cache-invalidated on product update events via Kafka.</p>
                </Card>

                {/* Recommendations */}
                <Card className="p-5">
                    <div className="mb-3 flex items-center gap-2">
                        <PackageSearch className="h-4 w-4 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Recommendations</h3>
                        <span className="ml-auto text-[11px] text-slate-400">Collaborative filtering · co-occurrence matrix</span>
                    </div>
                    <p className="mb-3 text-xs text-slate-500">Customers who viewed <strong>Ergonomic Office Chair Pro</strong> also bought:</p>
                    <div className="space-y-2">
                        {recommendations.map(rec => (
                            <div key={rec.id} className="flex items-center justify-between rounded-md border border-ink-600/8 px-3 py-2.5 hover:bg-paper-100/50 transition-colors">
                                <div>
                                    <p className="text-sm font-medium text-ink-800">{rec.name}</p>
                                    <p className="text-[11px] text-slate-500">{rec.sku}</p>
                                </div>
                                <span className="font-mono-num text-sm font-semibold text-ink-900">${rec.price.toFixed(2)}</span>
                            </div>
                        ))}
                    </div>
                </Card>
            </div>

            {/* Search Analytics Table */}
            <Card className="mt-5">
                <CardHeader title="Search Analytics" subtitle="Tenant search counts and zero-result searches from the last 7 days" action={
                    <span className="text-[11px] text-slate-500">Last 7 days</span>
                } />
                <div className="grid grid-cols-1 gap-5 p-5 lg:grid-cols-3">
                    <div className="lg:col-span-2">
                        <div className="overflow-x-auto">
                            <table className="w-full text-sm">
                                <thead>
                                    <tr className="border-b border-ink-600/8">
                                        {['Query', 'Searches', 'Results served', 'CTR', 'Trend'].map(h => (
                                            <th key={h} className="pb-2 text-left text-[11px] font-semibold uppercase tracking-wider text-slate-500">{h}</th>
                                        ))}
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-ink-600/5">
                                    {analytics.map(row => (
                                        <tr key={row.query} className={clsx('hover:bg-paper-100/50 transition-colors', (row.zeroResultHits ?? (row.results === 0 ? row.hits : 0)) > 0 && 'bg-crimson-50/30')}>
                                            <td className="py-2.5 font-medium text-ink-800">
                                                <div className="flex items-center gap-1.5">
                                                    {(row.zeroResultHits ?? (row.results === 0 ? row.hits : 0)) > 0 && <AlertCircle className="h-3.5 w-3.5 text-crimson-500" />}
                                                    {row.query}
                                                </div>
                                            </td>
                                            <td className="py-2.5 font-mono-num text-ink-700">{row.hits.toLocaleString()}</td>
                                            <td className="py-2.5 font-mono-num">
                                                <span className={clsx('font-semibold', row.results === 0 ? 'text-crimson-500' : 'text-ink-700')}>{row.results}</span>
                                            </td>
                                            <td className="py-2.5">
                                                {row.ctr === null ? (
                                                    <span className="text-xs text-slate-400">N/A</span>
                                                ) : (
                                                    <div className="flex items-center gap-2">
                                                        <div className="h-1.5 w-16 rounded-full bg-paper-100">
                                                            <div className={clsx('h-full rounded-full', row.ctr >= 60 ? 'bg-ledger-500' : row.ctr >= 40 ? 'bg-amber-500' : 'bg-crimson-500')} style={{ width: `${row.ctr}%` }} />
                                                        </div>
                                                        <span className="text-xs font-medium text-ink-700">{row.ctr}%</span>
                                                    </div>
                                                )}
                                            </td>
                                            <td className="py-2.5">
                                                {row.ctr === null ? <span className="text-xs text-slate-300">—</span> : row.ctr >= 60 ? <TrendingUp className="h-4 w-4 text-ledger-500" /> : row.ctr >= 30 ? <Minus className="h-4 w-4 text-slate-400" /> : <TrendingDown className="h-4 w-4 text-crimson-500" />}
                                            </td>
                                        </tr>
                                    ))}
                                </tbody>
                            </table>
                        </div>
                    </div>
                    <div>
                        <h4 className="mb-2 text-xs font-semibold text-slate-500 uppercase tracking-wider">Hits by query</h4>
                        <ResponsiveContainer width="100%" height={260}>
                            <BarChart data={analytics.slice(0, 6)} layout="vertical">
                                <CartesianGrid strokeDasharray="3 3" stroke="#E7E9EC" horizontal={false} />
                                <XAxis type="number" hide />
                                <YAxis type="category" dataKey="query" width={130} tick={{ fontSize: 10, fill: '#6C7686' }} axisLine={false} tickLine={false} tickFormatter={s => s.length > 18 ? s.slice(0, 18) + '…' : s} />
                                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E7E9EC', fontSize: 12 }} />
                                <Bar dataKey="hits" fill="#4F5DFF" radius={[0, 4, 4, 0]} barSize={14} />
                            </BarChart>
                        </ResponsiveContainer>
                    </div>
                </div>
            </Card>

            {/* Reindex Controls */}
            <Card className="mt-5 p-5">
                <div className="flex items-start justify-between gap-4">
                    <div>
                        <div className="flex items-center gap-2 mb-1">
                            <RefreshCw className="h-4 w-4 text-slate-500" />
                            <h3 className="font-display text-sm font-semibold text-ink-900">Elasticsearch Reindex</h3>
                        </div>
                        <p className="text-xs text-slate-500">A persistent job indexes tenant products in bounded batches and can resume after a worker interruption.</p>
                    </div>
                    <div className="flex gap-2 shrink-0">
                        <Button variant="secondary" size="sm" icon={reindexing ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <RefreshCw className="h-3.5 w-3.5" />} onClick={() => handleReindex('incremental')} disabled={reindexing}>
                            Incremental reindex
                        </Button>
                        <Button variant="primary" size="sm" icon={reindexing ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <BarChart3 className="h-3.5 w-3.5" />} onClick={() => handleReindex('full')} disabled={reindexing}>
                            Full reindex
                        </Button>
                    </div>
                </div>
                {reindexing && (
                    <div className="mt-4 rounded-md border border-ink-600/10 bg-paper-100/50 p-4">
                        <div className="flex items-center gap-2 text-sm font-medium text-ink-800">
                            <Loader2 className="h-3.5 w-3.5 animate-spin text-trace-500" />
                            {reindexResult ? `Indexing ${reindexResult.processedCount.toLocaleString()} of ${reindexResult.expectedCount.toLocaleString()} products (${reindexResult.progressPercent}%)` : 'Queueing tenant reindex...'}
                        </div>
                        {reindexResult && (
                            <div className="mt-3 h-2 overflow-hidden rounded-full bg-white">
                                <div className="h-full rounded-full bg-trace-500 transition-all" style={{ width: `${reindexResult.progressPercent}%` }} />
                            </div>
                        )}
                    </div>
                )}
                {reindexResult && !reindexing && reindexResult.status === 'completed' && (
                    <div className="mt-4 rounded-md border border-ledger-500/20 bg-ledger-50/60 p-4 text-sm text-ledger-700">
                        Completed {reindexResult.type} reindex job: {reindexResult.indexedCount.toLocaleString()} indexed from {reindexResult.processedCount.toLocaleString()} products.
                    </div>
                )}
                {reindexResult && !reindexing && reindexResult.status === 'failed' && (
                    <div className="mt-4 flex items-center justify-between gap-4 rounded-md border border-crimson-500/20 bg-crimson-50/60 p-4 text-sm text-crimson-700">
                        <span>Reindex paused ({reindexResult.lastError ?? 'worker error'}). Progress is saved at {reindexResult.processedCount.toLocaleString()} products.</span>
                        <Button variant="secondary" size="sm" onClick={() => handleReindex(reindexResult.type, reindexResult.jobId)}>Resume job</Button>
                    </div>
                )}
            </Card>
        </div>
    )
}
