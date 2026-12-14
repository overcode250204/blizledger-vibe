import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Bell, LogOut, Menu, Search } from 'lucide-react'
import { useAuthStore } from '@/store/authStore'
import { useUIStore } from '@/store/uiStore'
import { opsApi } from '@/lib/mockApi'

export default function Topbar({ mobileNavOpen, onOpenMenu }: { mobileNavOpen: boolean; onOpenMenu: () => void }) {
  const { user, logout } = useAuthStore()
  const { sidebarCollapsed, pushToast } = useUIStore()
  const navigate = useNavigate()
  const [unread, setUnread] = useState(0)
  const [menuOpen, setMenuOpen] = useState(false)

  useEffect(() => {
    opsApi.unreadCount()
      .then(setUnread)
      .catch(error => pushToast({
        title: 'Unread count unavailable',
        description: error instanceof Error ? error.message : 'Could not load notification status.',
        variant: 'error',
      }))
  }, [pushToast])

  function handleSearch(event: React.KeyboardEvent<HTMLInputElement>) {
    if (event.key !== 'Enter') return
    const query = event.currentTarget.value.trim()
    if (!query) return
    navigate(`/products?q=${encodeURIComponent(query)}`)
    pushToast({
      title: 'Product search',
      description: `Searching products for “${query}”.`,
      variant: 'info',
    })
  }

  return (
    <header
      className="app-header fixed inset-x-0 top-0 z-30 flex h-16 items-center justify-between gap-3 border-b border-ink-600/12 bg-white px-4 sm:px-6"
      style={{ '--sidebar-width': sidebarCollapsed ? '72px' : '248px' } as React.CSSProperties}
    >
      <div className="flex min-w-0 items-center gap-3">
        <button
          onClick={onOpenMenu}
          className="-ml-1 rounded-sm p-2 text-ink-700 hover:bg-paper-100 lg:hidden"
          aria-label="Open navigation"
          aria-controls="primary-navigation"
          aria-expanded={mobileNavOpen}
        >
          <Menu className="h-5 w-5" />
        </button>
        <div className="min-w-0">
          <p className="truncate text-[13px] font-semibold text-ink-950">{user?.tenant.name}</p>
          <p className="text-[11px] text-slate-600">{user?.tenant.plan} workspace</p>
        </div>
      </div>

      <label className="hidden max-w-md flex-1 items-center gap-2 rounded-sm border border-ink-600/15 bg-paper-50 px-3 py-2 text-slate-500 md:flex">
        <Search aria-hidden="true" className="h-3.5 w-3.5 shrink-0" />
        <input
          aria-label="Search products"
          placeholder="Search products…"
          className="w-full bg-transparent text-sm text-ink-800 placeholder:text-slate-500 focus:outline-none"
          onKeyDown={handleSearch}
        />
      </label>

      <div className="flex items-center gap-2 sm:gap-3">
        <button
          onClick={() => navigate('/notifications')}
          className="relative rounded-sm p-2 text-slate-600 hover:bg-paper-100 hover:text-ink-900"
          aria-label={`Notifications, ${unread} unread`}
        >
          <Bell className="h-[18px] w-[18px]" />
          {unread > 0 && <span aria-hidden="true" className="absolute right-1.5 top-1.5 h-2 w-2 rounded-full bg-crimson-500 ring-2 ring-white" />}
        </button>

        <div
          className="relative"
          onKeyDown={(event) => {
            if (event.key === 'Escape') setMenuOpen(false)
          }}
          onBlur={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setMenuOpen(false)
          }}
        >
          <button
            onClick={() => setMenuOpen((open) => !open)}
            className="flex items-center gap-2 rounded-sm py-1 pl-1 pr-1.5 hover:bg-paper-100 sm:pr-2"
            aria-haspopup="menu"
            aria-expanded={menuOpen}
            aria-controls="account-menu"
          >
            <span aria-hidden="true" className="flex h-8 w-8 items-center justify-center rounded-sm bg-ink-900 text-xs font-semibold text-white">
              {user?.fullName.split(' ').map((part) => part[0]).slice(0, 2).join('')}
            </span>
            <span className="hidden text-left sm:block">
              <span className="block max-w-36 truncate text-xs font-semibold text-ink-800">{user?.fullName}</span>
              <span className="block text-[11px] text-slate-600">{user?.role}</span>
            </span>
          </button>
          {menuOpen && (
            <div id="account-menu" role="menu" className="absolute right-0 top-11 w-44 rounded-sm border border-ink-600/15 bg-white p-1.5 shadow-pop">
              <button
                role="menuitem"
                onClick={() => {
                  void logout().catch(() => undefined).finally(() => navigate('/login'))
                }}
                className="flex min-h-9 w-full items-center gap-2 rounded-sm px-2.5 text-left text-sm text-ink-700 hover:bg-paper-100"
              >
                <LogOut aria-hidden="true" className="h-3.5 w-3.5" /> Sign out
              </button>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}
