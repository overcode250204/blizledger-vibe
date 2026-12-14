import { useEffect, useState } from 'react'
import { Plus, ShieldCheck, Save } from 'lucide-react'
import { PageHeader } from '@/components/ui/Misc'
import { Card, CardHeader } from '@/components/ui/Card'
import Badge from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { Modal } from '@/components/ui/Modal'
import { Input } from '@/components/ui/Field'
import { Role } from '@/types'
import { identityApi } from '@/lib/mockApi'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

const ALL_PERMISSIONS = [
  'order:approve', 'order:read', 'order:write', 'product:read', 'product:write',
  'inventory:read', 'inventory:write', 'payment:read', 'payment:write',
  'user:read', 'user:write', 'role:read', 'role:write', 'role:permissions:write', 'audit:read',
  'compliance:read', 'compliance:write', 'featureflag:read', 'featureflag:write',
  'apikey:read', 'apikey:write',
]

export default function Roles() {
  const [roles, setRoles] = useState<Role[] | null>(null)
  const [drafts, setDrafts] = useState<Record<string, string[]>>({})
  const [savingId, setSavingId] = useState<string | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [newName, setNewName] = useState('')
  const [newCode, setNewCode] = useState('')
  const { pushToast } = useUIStore()

  useEffect(() => {
    identityApi.listRoles().then((r) => {
      setRoles(r)
      setDrafts(Object.fromEntries(r.map((role) => [role.id, role.permissions])))
    })
  }, [])

  function togglePermission(roleId: string, perm: string) {
    setDrafts((d) => {
      const current = d[roleId] ?? []
      const next = current.includes(perm) ? current.filter((p) => p !== perm) : [...current, perm]
      return { ...d, [roleId]: next }
    })
  }

  async function save(role: Role) {
    setSavingId(role.id)
    try {
      await identityApi.updateRolePermissions(role.id, drafts[role.id] ?? [])
      setRoles((current) => current?.map((item) => item.id === role.id ? { ...item, permissions: drafts[role.id] ?? [] } : item) ?? null)
      pushToast({ title: 'Permissions updated', description: `Changes saved for ${role.name}.`, variant: 'success' })
    } catch (error) {
      pushToast({ title: 'Could not update permissions', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setSavingId(null)
    }
  }

  async function createRole(e: React.FormEvent) {
    e.preventDefault()
    setSavingId('new-role')
    try {
      const role = await identityApi.createRole({ name: newName.trim(), code: newCode.trim() })
      setRoles((current) => [...(current ?? []), role])
      setDrafts((current) => ({ ...current, [role.id]: [] }))
      setCreateOpen(false)
      setNewName('')
      setNewCode('')
      pushToast({ title: 'Role created', description: `${role.name} is ready to assign to team members.`, variant: 'success' })
    } catch (error) {
      pushToast({ title: 'Could not create role', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setSavingId(null)
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Team and access"
        title="Roles & permissions"
        description="Fine-grained authorization matrix configured per tenant."
        action={<Button variant="primary" icon={<Plus className="h-4 w-4" />} onClick={() => setCreateOpen(true)}>Create role</Button>}
      />

      {roles === null ? (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {Array.from({ length: 4 }).map((_, i) => (
            <div key={i} className="h-56 animate-pulse rounded-lg bg-ink-600/5" />
          ))}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
          {roles.map((role) => {
            const dirty = JSON.stringify([...(drafts[role.id] ?? [])].sort()) !== JSON.stringify([...role.permissions].sort())
            return (
              <Card key={role.id}>
                <CardHeader
                  title={role.name}
                  subtitle={role.description}
                  action={role.systemDefined ? <Badge tone="brand">System</Badge> : <Badge tone="neutral">Custom</Badge>}
                />
                <div className="p-5">
                  <p className="mb-2.5 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">
                    <ShieldCheck className="h-3.5 w-3.5" /> Capability claims
                  </p>
                  {role.permissions.includes('*') ? (
                    <p className="text-sm text-ink-700">Full unrestricted access to all tenant resources.</p>
                  ) : role.systemDefined ? (
                    <div className="flex flex-wrap gap-2">
                      {role.permissions.map((permission) => <Badge key={permission} tone="neutral">{permission}</Badge>)}
                    </div>
                  ) : (
                    <div className="flex flex-wrap gap-2">
                      {ALL_PERMISSIONS.map((perm) => {
                        const active = (drafts[role.id] ?? []).includes(perm)
                        return (
                          <button
                            key={perm}
                            onClick={() => togglePermission(role.id, perm)}
                            className={clsx(
                              'rounded-full border px-2.5 py-1 font-mono-num text-[11px] transition-colors',
                              active
                                ? 'border-ledger-500/30 bg-ledger-50 text-ledger-700'
                                : 'border-ink-600/12 bg-white text-slate-500 hover:border-ink-600/25'
                            )}
                          >
                            {perm}
                          </button>
                        )
                      })}
                    </div>
                  )}
                </div>
                {!role.systemDefined && !role.permissions.includes('*') && (
                  <div className="flex justify-end border-t border-ink-600/8 px-5 py-3">
                    <Button size="sm" variant="primary" disabled={!dirty} loading={savingId === role.id} icon={<Save className="h-3.5 w-3.5" />} onClick={() => save(role)}>
                      Save changes
                    </Button>
                  </div>
                )}
              </Card>
            )
          })}
        </div>
      )}

      <Modal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        title="Create a tenant role"
        description="New roles start without permissions. Add only the capabilities this team needs."
        footer={
          <>
            <Button variant="ghost" onClick={() => setCreateOpen(false)}>Cancel</Button>
            <Button variant="primary" form="create-role-form" type="submit" loading={savingId === 'new-role'} icon={<Plus className="h-4 w-4" />}>Create role</Button>
          </>
        }
      >
        <form id="create-role-form" onSubmit={createRole} className="space-y-4">
          <Input label="Role name" required maxLength={120} value={newName} onChange={(event) => setNewName(event.target.value)} placeholder="Warehouse manager" />
          <Input label="Role code" required minLength={2} maxLength={64} pattern="[A-Za-z][A-Za-z0-9_-]*" value={newCode} onChange={(event) => setNewCode(event.target.value.toUpperCase())} placeholder="WAREHOUSE_MANAGER" />
        </form>
      </Modal>
    </div>
  )
}
