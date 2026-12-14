import { useEffect, useMemo, useState } from 'react'
import { Lock, Pencil, Plus, Unlock, UserPlus } from 'lucide-react'
import { PageHeader, EmptyState, Pagination } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import { Table, Thead, Th, Tr, Td, TableSkeleton } from '@/components/ui/Table'
import { StatusBadge } from '@/components/ui/Badge'
import Button from '@/components/ui/Button'
import { Modal } from '@/components/ui/Modal'
import { Input, Select } from '@/components/ui/Field'
import { AppUser, PageResult, Role } from '@/types'
import { identityApi } from '@/lib/mockApi'
import { relativeTime } from '@/lib/utils'
import { useUIStore } from '@/store/uiStore'

const PAGE_SIZE = 6

export default function Users() {
  const [users, setUsers] = useState<PageResult<AppUser> | null>(null)
  const [roles, setRoles] = useState<Role[]>([])
  const [page, setPage] = useState(1)
  const [createOpen, setCreateOpen] = useState(false)
  const [editingUser, setEditingUser] = useState<AppUser | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const { pushToast } = useUIStore()

  function reload() {
    identityApi.listUsers(page - 1, PAGE_SIZE).then(setUsers)
  }
  useEffect(() => {
    identityApi.listUsers(page - 1, PAGE_SIZE).then(setUsers)
  }, [page])
  useEffect(() => {
    identityApi.listRoles().then(setRoles)
  }, [])

  const roleMap = useMemo(() => Object.fromEntries(roles.map((r) => [r.id, r.name])), [roles])
  const pageCount = Math.max(1, users?.totalPages ?? 1)

  async function toggleLock(u: AppUser) {
    setBusyId(u.id)
    try {
      await identityApi.setUserLock(u.id, u.status !== 'locked')
      reload()
      pushToast({
        title: u.status === 'locked' ? 'Account unlocked' : 'Account locked',
        description: u.status === 'locked' ? 'Sign-in access has been restored.' : 'Sign-in access has been paused.',
        variant: u.status === 'locked' ? 'success' : 'info',
      })
    } catch (error) {
      pushToast({ title: 'Could not update account', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <PageHeader
        eyebrow="Team and access"
        title="Team members"
        description="Provision, lock and manage corporate accounts within this tenant partition."
        action={
          <Button variant="primary" icon={<UserPlus className="h-4 w-4" />} onClick={() => setCreateOpen(true)}>
            Provision member
          </Button>
        }
      />

      <Card>
        {users === null ? (
          <TableSkeleton rows={6} cols={5} />
        ) : users.totalElements === 0 ? (
          <EmptyState title="No team members yet" description="Provision your first teammate to get started." />
        ) : (
          <>
            <Table>
              <Thead>
                <tr>
                  <Th>Member</Th>
                  <Th>Role</Th>
                  <Th>Status</Th>
                  <Th>Last login</Th>
                  <Th align="right">Actions</Th>
                </tr>
              </Thead>
              <tbody>
                {users.content.map((u) => (
                  <Tr key={u.id}>
                    <Td>
                      <div>
                        <p className="font-medium text-ink-900">{u.fullName}</p>
                        <p className="text-xs text-slate-500">{u.email}</p>
                      </div>
                    </Td>
                    <Td>{roleMap[u.roleId] ?? '—'}</Td>
                    <Td><StatusBadge status={u.status} kind="user" /></Td>
                    <Td className="text-xs text-slate-500">{u.lastLoginAt ? relativeTime(u.lastLoginAt) : 'Never signed in'}</Td>
                    <Td align="right">
                      <Button
                        size="sm"
                        variant="ghost"
                        icon={<Pencil className="h-3.5 w-3.5" />}
                        onClick={() => setEditingUser(u)}
                      >
                        Edit
                      </Button>
                      <Button
                        size="sm"
                        variant={u.status === 'locked' ? 'secondary' : 'ghost'}
                        loading={busyId === u.id}
                        icon={u.status === 'locked' ? <Unlock className="h-3.5 w-3.5" /> : <Lock className="h-3.5 w-3.5" />}
                        onClick={() => toggleLock(u)}
                      >
                        {u.status === 'locked' ? 'Unlock' : 'Freeze'}
                      </Button>
                    </Td>
                  </Tr>
                ))}
              </tbody>
            </Table>
            <Pagination page={page} pageCount={pageCount} onChange={setPage} total={users.totalElements} pageSize={PAGE_SIZE} />
          </>
        )}
      </Card>

      <UserFormModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        roles={roles}
        onSave={(input) => identityApi.createUser({ ...input, initialPassword: input.initialPassword ?? '' })}
        onCreated={() => {
          reload()
          pushToast({ title: 'Member created', description: 'The member is now part of this workspace.', variant: 'success' })
        }}
      />
      <UserFormModal
        open={editingUser !== null}
        user={editingUser ?? undefined}
        onClose={() => setEditingUser(null)}
        roles={roles}
        onSave={(input) => identityApi.updateUser(editingUser!.id, input)}
        onCreated={() => {
          setEditingUser(null)
          reload()
          pushToast({ title: 'Member updated', description: 'Workspace access details have been saved.', variant: 'success' })
        }}
      />
    </div>
  )
}

function UserFormModal({
  open,
  onClose,
  roles,
  user,
  onSave,
  onCreated,
}: {
  open: boolean
  onClose: () => void
  roles: Role[]
  user?: AppUser
  onSave: (input: { fullName: string; email: string; roleId: string; initialPassword?: string }) => Promise<AppUser>
  onCreated: () => void
}) {
  const { pushToast } = useUIStore()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [roleId, setRoleId] = useState(roles[0]?.id ?? '')
  const [initialPassword, setInitialPassword] = useState('')
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    if (!open) return
    setFullName(user?.fullName ?? '')
    setEmail(user?.email ?? '')
    setRoleId(user?.roleId ?? roles[0]?.id ?? '')
    setInitialPassword('')
  }, [open, roles, user])

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setLoading(true)
    try {
      await onSave({ fullName, email, roleId: roleId || roles[0]?.id || '', ...(user ? {} : { initialPassword }) })
      onCreated()
      onClose()
    } catch (error) {
      pushToast({ title: user ? 'Could not update member' : 'Could not create member', description: error instanceof Error ? error.message : 'Request failed', variant: 'error' })
    } finally {
      setLoading(false)
    }
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={user ? 'Edit team member' : 'Create a team member'}
      description={user ? 'Update the account details and tenant role.' : 'The account will be active immediately with the selected role.'}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button variant="primary" form="create-user-form" type="submit" loading={loading} icon={<Plus className="h-4 w-4" />}>
            {user ? 'Save changes' : 'Create account'}
          </Button>
        </>
      }
    >
      <form id="create-user-form" onSubmit={submit} className="space-y-4">
        <Input label="Full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Jane Doe" />
        <Input label="Work email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="jane@company.com" />
        {!user && <Input label="Temporary password" type="password" required minLength={12} maxLength={64} autoComplete="new-password" value={initialPassword} onChange={(e) => setInitialPassword(e.target.value)} />}
        <Select label="Role" required value={roleId} onChange={(e) => setRoleId(e.target.value)}>
          {roles.map((r) => (
            <option key={r.id} value={r.id}>{r.name}</option>
          ))}
        </Select>
      </form>
    </Modal>
  )
}
