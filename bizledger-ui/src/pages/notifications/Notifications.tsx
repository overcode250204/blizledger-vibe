import { useEffect, useState } from 'react'
import { AlertTriangle, Bell, CheckCheck, Info, ShieldAlert } from 'lucide-react'
import { PageHeader, EmptyState } from '@/components/ui/Misc'
import { Card } from '@/components/ui/Card'
import Button from '@/components/ui/Button'
import { AppNotification } from '@/types'
import { opsApi } from '@/lib/mockApi'
import { relativeTime, clsx } from '@/lib/utils'

const ICON: Record<AppNotification['severity'], React.ReactNode> = {
  info: <Info className="h-4 w-4 text-trace-500" />,
  warning: <AlertTriangle className="h-4 w-4 text-amber-500" />,
  critical: <ShieldAlert className="h-4 w-4 text-crimson-500" />,
}

export default function Notifications() {
  const [items, setItems] = useState<AppNotification[] | null>(null)

  function reload() {
    opsApi.listNotifications().then(setItems)
  }
  useEffect(reload, [])

  async function markRead(id: string) {
    await opsApi.markRead(id)
    reload()
  }

  async function markAllRead() {
    await opsApi.markAllRead()
    reload()
  }

  const unreadCount = items?.filter((n) => !n.read).length ?? 0

  return (
    <div>
      <PageHeader
        eyebrow="Workspace updates"
        title="Notifications"
        description="Situational alerts pushed in real time from the .NET worker processes."
        action={
          unreadCount > 0 ? (
            <Button
              variant="secondary"
              size="sm"
              icon={<CheckCheck className="h-3.5 w-3.5" />}
              onClick={markAllRead}
            >
              Mark all read
            </Button>
          ) : undefined
        }
      />

      <Card>
        {items === null ? (
          <div className="animate-pulse space-y-3 p-5">
            {Array.from({ length: 4 }).map((_, i) => (
              <div key={i} className="h-14 rounded-md bg-ink-600/5" />
            ))}
          </div>
        ) : items.length === 0 ? (
          <EmptyState icon={<Bell className="h-5 w-5" />} title="You're all caught up" />
        ) : (
          <ul className="divide-y divide-ink-600/8">
            {items.map((n) => (
              <li
                key={n.id}
                className={clsx('flex items-start gap-3.5 px-5 py-4 transition-colors', !n.read && 'bg-trace-50/30')}
              >
                <span className="mt-0.5 shrink-0">{ICON[n.severity]}</span>
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-2">
                    <p className={clsx('text-sm', n.read ? 'font-medium text-ink-700' : 'font-semibold text-ink-900')}>{n.title}</p>
                    {!n.read && <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-trace-500" />}
                  </div>
                  <p className="mt-0.5 text-sm text-slate-600">{n.message}</p>
                  <p className="mt-1 text-[11px] text-slate-400">{relativeTime(n.createdAt)}</p>
                </div>
                {!n.read && (
                  <Button size="sm" variant="ghost" onClick={() => markRead(n.id)}>
                    Mark read
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
