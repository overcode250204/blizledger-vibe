import { useEffect, useState } from 'react'
import {
    KeyRound, ShieldCheck, Smartphone, Plus, Trash2,
    CheckCircle2, XCircle, Copy, AlertTriangle,
    Chrome, Building2, Globe,
} from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { extendedApi, ApiKey, SsoProvider } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'
import { useAuthStore } from '@/store/authStore'
import { useNavigate } from 'react-router-dom'

const SCOPE_OPTIONS = [
    'order:read', 'order:write', 'order:approve', 'inventory:read', 'inventory:write',
    'product:read', 'product:write', 'payment:read', 'payment:write', 'reports:read',
    'reports:export', 'audit:read', 'user:read', 'user:write', 'apikey:read', 'apikey:write',
]

const SSO_ICONS: Record<string, React.ReactNode> = {
    'Okta': <div className="flex h-8 w-8 items-center justify-center rounded-md bg-[#007DC1]/10 text-[#007DC1] font-bold text-sm">O</div>,
    'Azure AD': <Building2 className="h-5 w-5 text-[#0078D4]" />,
    'Google Workspace': <Chrome className="h-5 w-5 text-[#EA4335]" />,
}

type Tab = 'sso' | 'mfa' | 'apikeys'

export default function SecurityCenter() {
    const [tab, setTab] = useState<Tab>('apikeys')
    const [providers, setProviders] = useState<SsoProvider[]>([])
    const [apiKeys, setApiKeys] = useState<ApiKey[]>([])
    const [mfaEnrolled, setMfaEnrolled] = useState(false)
    const [mfaSecret, setMfaSecret] = useState<string | null>(null)
    const [mfaQrUri, setMfaQrUri] = useState<string | null>(null)
    const [totpCode, setTotpCode] = useState('')
    const [enrolling, setEnrolling] = useState(false)
    const [verifying, setVerifying] = useState(false)
    const [showCreate, setShowCreate] = useState(false)
    const [keyName, setKeyName] = useState('')
    const [keyScopes, setKeyScopes] = useState<string[]>([])
    const [creating, setCreating] = useState(false)
    const [newKeyFull, setNewKeyFull] = useState<string | null>(null)
    const [securityError, setSecurityError] = useState<string | null>(null)
    const { pushToast } = useUIStore()
    const { user, logout } = useAuthStore()
    const navigate = useNavigate()
    const hasAllPermissions = user?.permissions?.includes('*') ?? false
    const availableScopes = hasAllPermissions
        ? SCOPE_OPTIONS
        : SCOPE_OPTIONS.filter(scope => user?.permissions?.includes(scope))
    const canReadApiKeys = hasAllPermissions || (user?.permissions?.includes('apikey:read') ?? false)
    const canWriteApiKeys = hasAllPermissions || (user?.permissions?.includes('apikey:write') ?? false)

    useEffect(() => {
        let active = true
        void Promise.all([
            extendedApi.listSsoProviders(),
            extendedApi.getMfaStatus(),
            canReadApiKeys ? extendedApi.listApiKeys() : Promise.resolve([] as ApiKey[]),
        ]).then(([providerRows, mfaStatus, keys]) => {
            if (!active) return
            setProviders(providerRows)
            setMfaEnrolled(mfaStatus.enabled)
            setApiKeys(keys)
        }).catch((error: unknown) => {
            if (active) setSecurityError(error instanceof Error ? error.message : 'Unable to load security settings.')
        })
        return () => { active = false }
    }, [canReadApiKeys])

    async function handleEnrollMfa() {
        setEnrolling(true)
        setSecurityError(null)
        try {
            const res = await extendedApi.enrollMfa()
            setMfaSecret(res.secret)
            setMfaQrUri(res.qrUri)
        } catch (error) {
            const message = error instanceof Error ? error.message : 'MFA enrollment could not start.'
            setSecurityError(message)
            pushToast({ title: 'MFA enrollment failed', description: message, variant: 'error' })
        } finally {
            setEnrolling(false)
        }
    }

    async function handleVerifyMfa() {
        if (totpCode.length !== 6) return
        setVerifying(true)
        setSecurityError(null)
        try {
            const res = await extendedApi.verifyMfa(totpCode)
            if (res.verified) {
                setMfaEnrolled(true); setMfaSecret(null); setMfaQrUri(null); setTotpCode('')
                pushToast({ title: 'MFA enabled', description: 'Sign in again to use the new MFA-protected session.', variant: 'success' })
                await logout()
                navigate('/login', { replace: true })
            }
        } catch (error) {
            const message = error instanceof Error ? error.message : 'The authenticator code was rejected.'
            setSecurityError(message)
            pushToast({ title: 'MFA verification failed', description: message, variant: 'error' })
        } finally {
            setVerifying(false)
        }
    }

    async function handleDisableMfa() {
        if (totpCode.length !== 6) return
        setVerifying(true)
        setSecurityError(null)
        try {
            await extendedApi.disableMfa(totpCode)
            pushToast({ title: 'MFA disabled', description: 'Sign in again to continue.', variant: 'info' })
            await logout()
            navigate('/login', { replace: true })
        } catch (error) {
            const message = error instanceof Error ? error.message : 'MFA could not be disabled.'
            setSecurityError(message)
            pushToast({ title: 'MFA disable failed', description: message, variant: 'error' })
        } finally {
            setVerifying(false)
        }
    }

    async function handleCreateKey() {
        if (!keyName) return
        setCreating(true)
        setSecurityError(null)
        try {
            const res = await extendedApi.createApiKey({ name: keyName, scopes: keyScopes })
            setApiKeys(prev => [res, ...prev])
            setNewKeyFull(res.fullKey)
            setKeyName(''); setKeyScopes(availableScopes.includes('order:read') ? ['order:read'] : availableScopes.slice(0, 1))
        } catch (error) {
            const message = error instanceof Error ? error.message : 'API key could not be created.'
            setSecurityError(message)
            pushToast({ title: 'API key creation failed', description: message, variant: 'error' })
        } finally {
            setCreating(false)
        }
    }

    async function handleRevoke(id: string) {
        try {
            await extendedApi.revokeApiKey(id)
            setApiKeys(prev => prev.map(k => k.id === id ? { ...k, status: 'revoked' as const } : k))
            pushToast({ title: 'API key revoked', description: 'The next Gateway validation will reject this key.', variant: 'info' })
        } catch (error) {
            const message = error instanceof Error ? error.message : 'API key could not be revoked.'
            setSecurityError(message)
            pushToast({ title: 'API key revocation failed', description: message, variant: 'error' })
        }
    }

    const TABS: { id: Tab; label: string; icon: React.ReactNode }[] = [
        { id: 'apikeys', label: 'API Keys', icon: <KeyRound className="h-4 w-4" /> },
        { id: 'sso', label: 'SSO Providers', icon: <Globe className="h-4 w-4" /> },
        { id: 'mfa', label: 'MFA Settings', icon: <Smartphone className="h-4 w-4" /> },
    ]

    return (
        <div>
            <PageHeader
                eyebrow="Authentication and API security"
                title="Security Center"
                description="SSO federation (OIDC/SAML), TOTP multi-factor authentication, and scoped API key management."
            />

            {/* Tabs */}
            <div className="mb-5 flex gap-1 rounded-lg bg-paper-100 p-1 w-fit">
                {TABS.map(t => (
                    <button
                        key={t.id}
                        onClick={() => setTab(t.id)}
                        className={clsx(
                            'flex items-center gap-1.5 rounded-md px-4 py-2 text-sm font-medium transition-all',
                            tab === t.id ? 'bg-white text-ink-900 shadow-card' : 'text-slate-600 hover:text-ink-800'
                        )}
                    >
                        {t.icon} {t.label}
                    </button>
                ))}
            </div>

            {securityError && (
                <div role="alert" className="mb-4 rounded-md border border-crimson-500/20 bg-crimson-50 px-3 py-2 text-sm text-crimson-600">
                    {securityError}
                </div>
            )}

            {/* API Keys Tab */}
            {tab === 'apikeys' && (
                <div className="space-y-5">
                    <Card>
                        <CardHeader
                            title="API Keys"
                            subtitle="Scoped, tenant-bound keys for server-to-server integrations. Keys are hashed at rest — never stored in plaintext."
                            action={
                                canWriteApiKeys ? (
                                    <Button variant="primary" size="sm" icon={<Plus className="h-3.5 w-3.5" />} onClick={() => setShowCreate(true)}>
                                        Create key
                                    </Button>
                                ) : undefined
                            }
                        />
                        <div className="overflow-x-auto">
                            <table className="w-full text-sm">
                                <thead>
                                    <tr className="border-b border-ink-600/8">
                                        {['Name', 'Prefix', 'Scopes', 'Last used', 'Expires', 'Status', ''].map(h => (
                                            <th key={h} className="px-5 py-3 text-left text-[11px] font-semibold uppercase tracking-wider text-slate-500">{h}</th>
                                        ))}
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-ink-600/5">
                                    {apiKeys.map(k => (
                                        <tr key={k.id} className={clsx('hover:bg-paper-100/50 transition-colors', k.status === 'revoked' && 'opacity-50')}>
                                            <td className="px-5 py-3 font-medium text-ink-800">{k.name}</td>
                                            <td className="px-5 py-3">
                                                <div className="flex items-center gap-1.5">
                                                    <code className="rounded bg-paper-100 px-2 py-0.5 text-[11px] font-mono text-ink-700">
                                                        {k.prefix}
                                                    </code>
                                                    <button aria-label={`Copy prefix for ${k.name}`} onClick={() => { void navigator.clipboard.writeText(k.prefix); pushToast({ title: 'Copied key prefix', description: 'The prefix cannot be used to authenticate.', variant: 'info' }) }}>
                                                        <Copy className="h-3.5 w-3.5 text-slate-400 hover:text-ink-700" />
                                                    </button>
                                                </div>
                                            </td>
                                            <td className="px-5 py-3">
                                                <div className="flex flex-wrap gap-1">
                                                    {k.scopes.map(s => (
                                                        <span key={s} className="rounded bg-trace-50 px-1.5 py-0.5 text-[10px] font-medium text-trace-500">{s}</span>
                                                    ))}
                                                </div>
                                            </td>
                                            <td className="px-5 py-3 text-xs text-slate-500">
                                                {k.lastUsedAt ? new Date(k.lastUsedAt).toLocaleString() : 'Never'}
                                            </td>
                                            <td className="px-5 py-3 text-xs text-slate-500">
                                                {k.expiresAt ? new Date(k.expiresAt).toLocaleDateString() : 'No expiry'}
                                            </td>
                                            <td className="px-5 py-3">
                                                <span className={clsx(
                                                    'inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium',
                                                    k.status === 'active' ? 'bg-ledger-50 text-ledger-600' : k.status === 'expired' ? 'bg-amber-50 text-amber-700' : 'bg-crimson-50 text-crimson-500'
                                                )}>
                                                    {k.status === 'active' ? <CheckCircle2 className="h-3 w-3" /> : <XCircle className="h-3 w-3" />}
                                                    {k.status}
                                                </span>
                                            </td>
                                            <td className="px-5 py-3">
                                                {k.status === 'active' && (
                                                    <Button variant="danger" size="sm" icon={<Trash2 className="h-3.5 w-3.5" />} onClick={() => handleRevoke(k.id)}>Revoke</Button>
                                                )}
                                            </td>
                                        </tr>
                                    ))}
                                    {apiKeys.length === 0 && (
                                        <tr><td colSpan={7} className="px-5 py-8 text-center text-sm text-slate-500">
                                            {canReadApiKeys ? 'No API keys have been created for this tenant.' : 'Your account does not have permission to list API keys.'}
                                        </td></tr>
                                    )}
                                </tbody>
                            </table>
                        </div>
                    </Card>

                    {/* Create Key Modal */}
                    {showCreate && (
                        <div className="fixed inset-0 z-50 flex items-center justify-center bg-ink-950/50 p-4">
                            <div className="w-full max-w-md rounded-md border border-ink-600/10 bg-white p-5 shadow-pop">
                                <h3 className="mb-4 font-display text-[15px] font-semibold text-ink-900">Create API Key</h3>
                                {newKeyFull ? (
                                    <div className="space-y-4">
                                        <div className="rounded-md border border-amber-500/30 bg-amber-50 p-3 text-xs text-amber-600">
                                            <AlertTriangle className="mb-1 h-4 w-4" />
                                            <strong>Copy this key now.</strong> It will never be shown again.
                                        </div>
                                        <div className="flex items-center gap-2 rounded-md bg-ink-900 px-3 py-2.5 font-mono text-xs text-ledger-500">
                                            <span className="flex-1 break-all">{newKeyFull}</span>
                                            <button onClick={() => { navigator.clipboard.writeText(newKeyFull!); pushToast({ title: 'Copied!', description: 'API key copied to clipboard', variant: 'success' }) }}>
                                                <Copy className="h-4 w-4 text-slate-400 hover:text-ledger-400" />
                                            </button>
                                        </div>
                                        <Button variant="primary" className="w-full" onClick={() => { setShowCreate(false); setNewKeyFull(null) }}>Done</Button>
                                    </div>
                                ) : (
                                    <div className="space-y-4">
                                        <div>
                                            <label className="mb-1.5 block text-xs font-medium text-ink-800">Key name</label>
                                            <input className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-sm focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20" placeholder="e.g. ERP Integration" value={keyName} onChange={e => setKeyName(e.target.value)} />
                                        </div>
                                        <div>
                                            <label className="mb-1.5 block text-xs font-medium text-ink-800">Scopes</label>
                                            <div className="flex flex-wrap gap-2">
                                                {availableScopes.length === 0 ? (
                                                    <p className="text-xs text-slate-500">No API key scopes are available to your account.</p>
                                                ) : availableScopes.map(s => (
                                                    <button key={s} onClick={() => setKeyScopes(prev => prev.includes(s) ? prev.filter(x => x !== s) : [...prev, s])}
                                                        className={clsx('rounded-full border px-2.5 py-1 text-[11px] font-medium transition-colors', keyScopes.includes(s) ? 'border-trace-500/30 bg-trace-50 text-trace-500' : 'border-ink-600/15 bg-white text-slate-600 hover:bg-paper-100')}>
                                                        {s}
                                                    </button>
                                                ))}
                                            </div>
                                        </div>
                                        <div className="flex justify-end gap-2">
                                            <Button variant="secondary" onClick={() => setShowCreate(false)}>Cancel</Button>
                                            <Button variant="primary" loading={creating} onClick={handleCreateKey} disabled={!keyName || keyScopes.length === 0 || keyScopes.some(scope => !availableScopes.includes(scope))}>Generate key</Button>
                                        </div>
                                    </div>
                                )}
                            </div>
                        </div>
                    )}
                </div>
            )}

            {/* SSO Providers Tab */}
            {tab === 'sso' && (
                <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                    {providers.map(p => (
                        <Card key={p.id} className="p-5">
                            <div className="flex items-center gap-3 mb-4">
                                <div className="flex h-10 w-10 items-center justify-center rounded-lg border border-ink-600/10 bg-paper-100">
                                    {SSO_ICONS[p.name]}
                                </div>
                                <div>
                                    <p className="font-display text-sm font-semibold text-ink-900">{p.name}</p>
                                    <p className="text-[11px] text-slate-500">{p.protocol}</p>
                                </div>
                            </div>
                            <div className="mb-4">
                                <span className={clsx(
                                    'inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[11px] font-medium',
                                    p.status === 'configured' ? 'bg-ledger-50 text-ledger-600' : 'bg-paper-100 text-slate-500'
                                )}>
                                    {p.status === 'configured' ? <CheckCircle2 className="h-3 w-3" /> : <XCircle className="h-3 w-3" />}
                                    {p.status === 'configured' ? 'Configured' : 'Not configured'}
                                </span>
                            </div>
                            <Button variant={p.status === 'configured' ? 'secondary' : 'primary'} size="sm" className="w-full">
                                {p.status === 'configured' ? 'Manage' : `Configure ${p.name}`}
                            </Button>
                            {p.status === 'configured' && (
                                <div className="mt-3 rounded-md bg-paper-100/70 px-3 py-2 text-[10px] text-slate-500">
                                    <div>Callback: <code className="font-mono">/auth/sso/{p.name.toLowerCase().replace(/ /g, '-')}/callback</code></div>
                                </div>
                            )}
                        </Card>
                    ))}
                </div>
            )}

            {/* MFA Tab */}
            {tab === 'mfa' && (
                <Card className="max-w-lg p-6">
                    <div className="flex items-center gap-3 mb-5">
                        <div className={clsx('flex h-10 w-10 items-center justify-center rounded-lg', mfaEnrolled ? 'bg-ledger-50' : 'bg-paper-100')}>
                            <ShieldCheck className={clsx('h-5 w-5', mfaEnrolled ? 'text-ledger-600' : 'text-slate-400')} />
                        </div>
                        <div>
                            <p className="font-display text-sm font-semibold text-ink-900">TOTP Multi-Factor Authentication</p>
                            <p className="text-xs text-slate-500">RFC 6238 · Compatible with Google Authenticator, Authy, 1Password</p>
                        </div>
                    </div>

                    {mfaEnrolled ? (
                        <div className="space-y-3">
                            <div className="flex items-center gap-2 rounded-md border border-ledger-500/20 bg-ledger-50 px-3 py-2.5">
                                <CheckCircle2 className="h-4 w-4 text-ledger-600" />
                                <span className="text-sm font-medium text-ledger-700">MFA is enabled on your account</span>
                            </div>
                            <div>
                                <label htmlFor="mfa-disable-code" className="mb-1.5 block text-xs font-medium text-ink-800">Authenticator code to disable MFA</label>
                                <input
                                    id="mfa-disable-code"
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-center font-mono text-lg tracking-[0.5em] focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    inputMode="numeric" autoComplete="one-time-code" maxLength={6} placeholder="000000"
                                    value={totpCode} onChange={e => setTotpCode(e.target.value.replace(/\D/g, ''))}
                                />
                            </div>
                            <Button variant="danger" size="sm" loading={verifying} disabled={totpCode.length !== 6} onClick={handleDisableMfa}>
                                Disable MFA and sign out
                            </Button>
                        </div>
                    ) : mfaSecret ? (
                        <div className="space-y-4">
                            <div className="rounded-md border border-ink-600/10 bg-paper-100/50 p-4 text-center">
                                <p className="mb-2 text-xs text-slate-500">Enter this setup key in your authenticator app</p>
                                <code className="mt-2 block font-mono text-xs text-ink-700">{mfaSecret}</code>
                                {mfaQrUri && <code className="mt-2 block break-all text-left font-mono text-[10px] text-slate-500">{mfaQrUri}</code>}
                            </div>
                            <div>
                                <label className="mb-1.5 block text-xs font-medium text-ink-800">Enter 6-digit code to verify</label>
                                <input
                                    className="w-full rounded-md border border-ink-600/15 px-3 py-2 text-center font-mono text-lg tracking-[0.5em] focus:border-ledger-500 focus:outline-none focus:ring-2 focus:ring-ledger-500/20"
                                    inputMode="numeric" autoComplete="one-time-code" maxLength={6} placeholder="000000" value={totpCode}
                                    onChange={e => setTotpCode(e.target.value.replace(/\D/g, ''))}
                                />
                            </div>
                            <Button variant="primary" className="w-full" loading={verifying} onClick={handleVerifyMfa} disabled={totpCode.length !== 6}>
                                Verify & Enable MFA
                            </Button>
                        </div>
                    ) : (
                        <div className="space-y-3">
                            <p className="text-sm text-slate-600">MFA is not enabled. Enable TOTP-based authentication to add an extra layer of security.</p>
                            <Button variant="primary" loading={enrolling} onClick={handleEnrollMfa} icon={<Smartphone className="h-4 w-4" />}>
                                Enroll MFA
                            </Button>
                        </div>
                    )}
                </Card>
            )}
        </div>
    )
}
