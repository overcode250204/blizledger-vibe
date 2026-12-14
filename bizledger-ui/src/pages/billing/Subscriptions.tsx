import { useEffect, useState } from 'react'
import {
    Calendar, CheckCircle2,
    AlertTriangle, XCircle, ArrowRight, Plus,
    Undo2, ArrowLeftRight
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, StatCard } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { billingApi, extendedApi, FxRateSnapshot, Subscription, isRealBeEnabled } from '@/lib/mockApi'
import { PaymentEvent } from '@/types'
import { useUIStore } from '@/store/uiStore'
import { clsx, formatCurrency } from '@/lib/utils'

type RefundLog = { id: string; paymentId: string; amount: number; timestamp: string }

export default function Subscriptions() {
    const [fxSnapshot, setFxSnapshot] = useState<FxRateSnapshot | null>(null)
    const [fxError, setFxError] = useState<string | null>(null)
    const [subscriptions, setSubscriptions] = useState<Subscription[]>([])
    const [payments, setPayments] = useState<PaymentEvent[]>([])
    const [refundLogs, setRefundLogs] = useState<RefundLog[]>([])

    // FX Calculator State
    const [calcAmount, setCalcAmount] = useState('100')
    const [calcTarget, setCalcTarget] = useState('EUR')

    // Refund Form State
    const [refundPaymentId, setRefundPaymentId] = useState('')
    const [refunding, setRefunding] = useState(false)

    // Subscription Modal State
    const [showAddSub, setShowAddSub] = useState(false)
    const [subPlan, setSubPlan] = useState('Enterprise Pro')
    const [subCustomer, setSubCustomer] = useState('')
    const [subAmount, setSubAmount] = useState('1200')
    const [addingSub, setAddingSub] = useState(false)

    const { pushToast } = useUIStore()

    useEffect(() => {
        extendedApi.listFxRates()
            .then(setFxSnapshot)
            .catch((error: unknown) => setFxError(
                error instanceof Error ? error.message : 'Exchange rates are unavailable.'
            ))
        extendedApi.listSubscriptions().then(setSubscriptions).catch((error: unknown) => pushToast({
            title: 'Could not load subscriptions',
            description: error instanceof Error ? error.message : 'Request failed',
            variant: 'error',
        }))
        billingApi.listPayments().then(setPayments)
            .catch((error: unknown) => pushToast({
                title: 'Could not load payment transactions',
                description: error instanceof Error ? error.message : 'Request failed',
                variant: 'error',
            }))
    }, [pushToast])

    async function handleRefund(e: React.FormEvent) {
        e.preventDefault()
        const selectedPayment = payments.find(payment => payment.id === refundPaymentId && payment.status === 'succeeded')
        if (!selectedPayment) {
            pushToast({ title: 'Choose a successful payment', description: 'Only successful, unreversed transactions can be refunded.', variant: 'error' })
            return
        }
        setRefunding(true)
        try {
            const res = await extendedApi.refundPayment(refundPaymentId, selectedPayment.amount)
            if (res.status !== 'SUCCESS') throw new Error('The provider did not confirm this refund.')
            setRefundLogs(prev => [{
                id: res.refundId,
                paymentId: refundPaymentId,
                amount: res.refundedAmount,
                timestamp: new Date().toISOString(),
            }, ...prev])
            setPayments(prev => prev.filter(payment => payment.id !== refundPaymentId))
            setRefundPaymentId('')
            pushToast({
                title: 'Refund recorded',
                description: `Provider reference ${res.refundId}`,
                variant: 'success',
            })
        } catch (error) {
            pushToast({
                title: 'Refund failed',
                description: error instanceof Error ? error.message : 'Request failed',
                variant: 'error',
            })
        } finally {
            setRefunding(false)
        }
    }

    async function handleCreateSub() {
        if (!subCustomer || !subAmount) return
        if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(subCustomer.trim())) {
            pushToast({ title: 'Customer ID is invalid', description: 'Enter the customer UUID used by the billing system.', variant: 'error' })
            return
        }
        setAddingSub(true)
        try {
            const res = await extendedApi.createSubscription({
                plan: subPlan,
                customer: subCustomer,
                amount: parseFloat(subAmount),
                currency: 'USD'
            })
            setSubscriptions(prev => [res, ...prev])
            setShowAddSub(false)
            setSubCustomer('')
            pushToast({ title: 'Subscription created', description: `${subPlan} was saved by the selected backend.`, variant: 'success' })
        } catch (error) {
            pushToast({ title: 'Could not create subscription', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
        } finally {
            setAddingSub(false)
        }
    }

    async function handleCancelSub(id: string) {
        if (!confirm('Are you sure you want to cancel this subscription?')) return
        try {
            const res = await extendedApi.cancelSubscription(id, false)
            setSubscriptions(prev => prev.map(s => s.id === id ? res : s))
            pushToast({ title: 'Cancellation saved', description: 'The subscription will end at the current period boundary.', variant: 'info' })
        } catch (error) {
            pushToast({ title: 'Could not cancel subscription', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
        }
    }

    const fxRates = fxSnapshot?.rates ?? []
    const selectedRate = fxRates.find(r => r.code === calcTarget)?.rate
    const calcResult = selectedRate == null ? null : (parseFloat(calcAmount) || 0) * selectedRate

    const activeSubCount = subscriptions.filter(s => s.status === 'active').length
    const mrrByCurrency = subscriptions
        .filter(s => s.status === 'active')
        .reduce<Record<string, number>>((totals, subscription) => {
            const monthlyAmount = subscription.billingCycle === 'YEARLY'
                ? subscription.amount / 12
                : subscription.amount
            totals[subscription.currency] = (totals[subscription.currency] ?? 0) + monthlyAmount
            return totals
        }, {})
    const totalMrr = Object.entries(mrrByCurrency)
        .map(([currency, amount]) => formatCurrency(amount, currency))
        .join(' · ') || '—'

    return (
        <div>
            <PageHeader
                eyebrow="Billing and subscriptions"
                title="Subscriptions & FX Management"
                description="Subscription management, provider-backed refunds and exchange-rate quotes."
            />

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3 mb-5">
                <StatCard
                    label="Active subscriptions"
                    value={String(activeSubCount)}
                    delta="Recurring customers"
                    deltaTone="success"
                />
                <StatCard
                    label="Estimated MRR"
                    value={totalMrr}
                    delta="Monthly amounts grouped by currency"
                    deltaTone="success"
                />
                <StatCard
                    label="Refunds this session"
                    value={String(refundLogs.length)}
                    delta="Provider-confirmed requests"
                    deltaTone="neutral"
                />
            </div>

            <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
                {/* FX Rates */}
                <Card className="p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <ArrowLeftRight className="h-4.5 w-4.5 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Exchange Rates</h3>
                        <span className="ml-auto text-[11px] text-slate-400">
                            {fxSnapshot?.mode === 'MOCK'
                                ? 'Mock sample'
                                : fxSnapshot
                                    ? `Live · ${fxSnapshot.source}`
                                    : isRealBeEnabled() ? 'Live rates unavailable' : 'Mock sample'}
                        </span>
                    </div>

                    <div className="space-y-4">
                        {fxError && (
                            <p role="alert" className="rounded-md bg-amber-50 px-3 py-2 text-xs text-amber-800">
                                Live exchange rates could not be loaded: {fxError}
                            </p>
                        )}
                        {!fxError && fxRates.length === 0 && (
                            <p className="rounded-md bg-slate-50 px-3 py-2 text-xs text-slate-600">
                                No exchange rates are available from the selected provider.
                            </p>
                        )}
                        <div className="divide-y divide-ink-600/5">
                            {fxRates.map(r => (
                                <div key={r.code} className="flex justify-between py-2 text-xs">
                                    <div>
                                        <span className="font-medium text-ink-800">{r.currency} </span>
                                        <span className="font-mono text-slate-500">({r.code})</span>
                                    </div>
                                    <div className="text-right">
                                        <span className="font-mono font-medium text-ink-900">{r.rate.toLocaleString()}</span>
                                        <span className={clsx(
                                            'ml-2 font-mono text-[10px]',
                                            (r.change24h ?? 0) > 0 ? 'text-ledger-600' : 'text-crimson-500'
                                        )}>
                                            {r.change24h == null ? '—' : r.change24h > 0 ? `+${r.change24h}` : r.change24h}
                                        </span>
                                    </div>
                                </div>
                            ))}
                        </div>

                        {/* Currency conversion calculator */}
                        <div className="border-t border-ink-600/8 pt-4 space-y-3">
                            <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">Conversion Utility</span>
                            <div className="flex gap-2 items-center">
                                <div className="relative flex-1">
                                    <input
                                        type="number"
                                        value={calcAmount}
                                        onChange={e => setCalcAmount(e.target.value)}
                                        className="w-full rounded-md border border-ink-600/15 pl-6 pr-3 py-1.5 text-xs font-mono focus:border-ledger-500 focus:outline-none"
                                    />
                                    <span className="absolute left-2.5 top-2 text-[10px] text-slate-400">
                                        {fxSnapshot?.baseCurrency ?? '—'}
                                    </span>
                                </div>
                                <ArrowRight className="h-3.5 w-3.5 text-slate-450 shrink-0" />
                                <select
                                    value={calcTarget}
                                    onChange={e => setCalcTarget(e.target.value)}
                                    disabled={fxRates.length === 0}
                                    className="rounded-md border border-ink-600/15 px-2 py-1.5 text-xs bg-white focus:outline-none"
                                >
                                    {fxRates.map(r => <option key={r.code} value={r.code}>{r.code}</option>)}
                                </select>
                                <div className="rounded-md bg-paper-100 px-3 py-1.5 text-xs font-mono font-semibold text-ink-900 flex-1 text-right">
                                    {calcResult == null
                                        ? '—'
                                        : calcResult.toLocaleString(undefined, { maximumFractionDigits: 2 })}
                                </div>
                            </div>
                        </div>
                    </div>
                </Card>

                {/* Double entry refund logs */}
                <Card className="p-5">
                    <div className="mb-4 flex items-center gap-2">
                        <Undo2 className="h-4.5 w-4.5 text-crimson-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Payment Refunds</h3>
                    </div>

                    <form onSubmit={handleRefund} className="space-y-4">
                        <div>
                            <label className="mb-1 block text-xs text-slate-500">Successful payment</label>
                            <select
                                className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-xs font-mono focus:border-ledger-500 focus:outline-none"
                                value={refundPaymentId}
                                required
                                onChange={e => setRefundPaymentId(e.target.value)}>
                                <option value="">Choose a payment</option>
                                {payments.filter(payment => payment.status === 'succeeded').map(payment => (
                                    <option key={payment.id} value={payment.id}>
                                        {payment.id} · {payment.amount.toLocaleString()}
                                    </option>
                                ))}
                            </select>
                        </div>
                        <div>
                            <label className="mb-1 block text-xs text-slate-500">Refund amount (full original amount)</label>
                            <div className="rounded-md border border-ink-600/15 bg-paper-100 px-3 py-2 text-xs font-mono">
                                {payments.find(payment => payment.id === refundPaymentId)?.amount.toLocaleString() ?? 'Choose a payment'}
                            </div>
                        </div>
                        <Button variant="danger" size="sm" type="submit" loading={refunding} className="w-full">
                            Refund full payment
                        </Button>
                    </form>

                    {/* Refund entries */}
                    {refundLogs.length > 0 && (
                        <div className="mt-4 border-t border-ink-600/5 pt-4 space-y-2">
                            <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">Refunds initiated this session</span>
                            <div className="max-h-40 overflow-y-auto space-y-2 pr-1">
                                {refundLogs.map(log => (
                                    <div key={log.id} className="rounded-md bg-crimson-50/20 border border-crimson-250 border-crimson-500/10 p-2.5 text-[11px] text-ink-800">
                                        <div className="flex justify-between font-mono font-medium text-[10px] text-slate-500 mb-1">
                                            <span>{log.id}</span>
                                            <span>-{log.amount.toLocaleString()}</span>
                                        </div>
                                        <div className="flex justify-between text-[10px] text-slate-450">
                                            <span>Ref ID: {log.id}</span>
                                            <span>{new Date(log.timestamp).toLocaleTimeString()}</span>
                                        </div>
                                    </div>
                                ))}
                            </div>
                        </div>
                    )}
                </Card>

                {/* Subscriptions List */}
                <Card className="p-5 flex flex-col justify-between">
                    <div className="mb-4 flex items-center gap-2">
                        <Calendar className="h-4.5 w-4.5 text-trace-500" />
                        <h3 className="font-display text-sm font-semibold text-ink-900">Subscription Plans</h3>
                        <Button
                            variant="secondary"
                            size="sm"
                            icon={<Plus className="h-3 w-3" />}
                            className="ml-auto scale-90"
                            onClick={() => setShowAddSub(true)}
                        >
                            Add Sub
                        </Button>
                    </div>

                    <div className="space-y-3 flex-1 overflow-y-auto max-h-80 pr-1">
                        {subscriptions.map(sub => (
                            <div key={sub.id} className="rounded-md bg-paper-100/50 border border-ink-600/5 p-3 text-xs flex justify-between items-start gap-4">
                                <div className="min-w-0 flex-1">
                                    <div className="flex items-center gap-1.5">
                                        <span className="font-semibold text-ink-950 font-display">{sub.plan}</span>
                                        <span className={clsx(
                                        'inline-flex items-center gap-0.5 rounded-full px-1.5 py-0.5 text-[9px] font-semibold capitalize',
                                            sub.status === 'active' ? 'bg-ledger-50 text-ledger-600' :
                                                (sub.status === 'past_due' || sub.status === 'cancel_at_period_end') ? 'bg-amber-50 text-amber-600' : 'bg-paper-100 text-slate-500'
                                        )}>
                                            {sub.status === 'active' ? <CheckCircle2 className="h-2 w-2" /> : (sub.status === 'past_due' || sub.status === 'cancel_at_period_end') ? <AlertTriangle className="h-2 w-2" /> : <XCircle className="h-2 w-2" />}
                                            {sub.status.replace('_', ' ')}
                                        </span>
                                    </div>
                                    <p className="truncate text-slate-500 mt-0.5 font-medium">{sub.customer}</p>
                                    <p className="text-[10px] text-slate-450 mt-1">
                                        {sub.nextBillingAt ? `Next bill: ${new Date(sub.nextBillingAt).toLocaleDateString()}` : 'Expired'}
                                    </p>
                                </div>
                                <div className="text-right flex flex-col items-end justify-between h-full gap-2 shrink-0">
                                    <span className="font-mono-num font-semibold text-ink-900">{formatCurrency(sub.amount, sub.currency)}</span>
                                    <span className="text-[9px] text-slate-450">/{sub.billingCycle === 'YEARLY' ? 'year' : 'month'}</span>
                                    {sub.status === 'active' && (
                                        <Button
                                            variant="ghost"
                                            size="sm"
                                            className="px-1 py-0.5 h-auto text-[10px] hover:text-crimson-600"
                                            onClick={() => handleCancelSub(sub.id)}
                                        >
                                            Cancel
                                        </Button>
                                    )}
                                </div>
                            </div>
                        ))}
                    </div>
                </Card>
            </div>

            {/* Add Subscription Modal */}
            {showAddSub && (
                <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink-950/50 p-4">
                    <div className="w-full max-w-sm rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                        <h3 className="mb-4 font-display text-[15px] font-semibold text-ink-900">Provision Subscription</h3>
                        <div className="space-y-4">
                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Plan Model</label>
                                <select
                                    value={subPlan}
                                    onChange={e => setSubPlan(e.target.value)}
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm bg-white focus:outline-none"
                                >
                                    <option value="Enterprise Pro">Enterprise Pro ($1,200/mo)</option>
                                    <option value="Growth">Growth ($499/mo)</option>
                                    <option value="Starter">Starter ($199/mo)</option>
                                </select>
                            </div>

                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Customer ID (UUID)</label>
                                <input
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    placeholder="00000000-0000-0000-0000-000000000000"
                                    value={subCustomer}
                                    required
                                    onChange={e => setSubCustomer(e.target.value)}
                                />
                            </div>

                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Custom Monthly Pricing (USD)</label>
                                <div className="relative">
                                    <input
                                        type="number"
                                        className="w-full rounded-md border border-ink-600/15 pl-6 pr-3 py-2 text-sm focus:border-ledger-500 focus:outline-none"
                                        value={subAmount}
                                        required
                                        onChange={e => setSubAmount(e.target.value)}
                                    />
                                    <span className="absolute left-2.5 top-2 text-sm text-slate-400">$</span>
                                </div>
                            </div>
                        </div>

                        <div className="mt-5 flex justify-end gap-2">
                            <Button variant="secondary" onClick={() => setShowAddSub(false)}>Cancel</Button>
                            <Button variant="primary" loading={addingSub} onClick={handleCreateSub} disabled={!subCustomer || !subAmount}>
                                Provision Subscriber
                            </Button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    )
}
