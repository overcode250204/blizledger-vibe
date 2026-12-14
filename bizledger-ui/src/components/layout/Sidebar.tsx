import { NavLink } from 'react-router-dom'
import {
  LayoutDashboard,
  Users,
  ShieldCheck,
  Boxes,
  Tags,
  Warehouse,
  ClipboardList,
  ReceiptText,
  ScrollText,
  Bell,
  BookOpenCheck,
  ChevronsLeft,
  X,
  Radio,
  KeyRound,
  BrainCircuit,
  HeartPulse,
  Scale,
  Repeat2,
} from 'lucide-react'
import { useUIStore } from '@/store/uiStore'
import { clsx } from '@/lib/utils'

type NavItem = { to: string; label: string; icon: React.ReactNode; badge?: number }
type NavGroup = { title: string; items: NavItem[] }

const GROUPS: NavGroup[] = [
  {
    title: 'Overview',
    items: [{ to: '/', label: 'Dashboard', icon: <LayoutDashboard className="h-4 w-4" /> }],
  },
  {
    title: 'Identity & RBAC',
    items: [
      { to: '/users', label: 'Team members', icon: <Users className="h-4 w-4" /> },
      { to: '/roles', label: 'Roles & permissions', icon: <ShieldCheck className="h-4 w-4" /> },
    ],
  },
  {
    title: 'Catalog & Pricing',
    items: [
      { to: '/products', label: 'Products', icon: <Boxes className="h-4 w-4" /> },
      { to: '/categories', label: 'Categories', icon: <Tags className="h-4 w-4" /> },
    ],
  },
  {
    title: 'Inventory',
    items: [{ to: '/inventory', label: 'Stock & reservations', icon: <Warehouse className="h-4 w-4" /> }],
  },
  {
    title: 'Orders',
    items: [{ to: '/orders', label: 'Order lifecycle', icon: <ClipboardList className="h-4 w-4" /> }],
  },
  {
    title: 'Billing',
    items: [{ to: '/invoices', label: 'Invoices & payments', icon: <ReceiptText className="h-4 w-4" /> }],
  },
  {
    title: 'Governance',
    items: [
      { to: '/audit-logs', label: 'Audit logs', icon: <ScrollText className="h-4 w-4" /> },
      { to: '/notifications', label: 'Notifications', icon: <Bell className="h-4 w-4" /> },
    ],
  },
  {
    title: 'Platform',
    items: [
      { to: '/realtime', label: 'Real-Time Hub', icon: <Radio className="h-4 w-4" /> },
      { to: '/security', label: 'Security Center', icon: <KeyRound className="h-4 w-4" /> },
      { to: '/platform', label: 'Platform Health', icon: <HeartPulse className="h-4 w-4" /> },
    ],
  },
  {
    title: 'Intelligence',
    items: [
      { to: '/search-intel', label: 'Search Intel', icon: <BrainCircuit className="h-4 w-4" /> },
      { to: '/compliance', label: 'Compliance', icon: <Scale className="h-4 w-4" /> },
      { to: '/subscriptions', label: 'Subscriptions', icon: <Repeat2 className="h-4 w-4" /> },
    ],
  },
]

export default function Sidebar({ mobileOpen, onClose }: { mobileOpen: boolean; onClose: () => void }) {
  const { sidebarCollapsed, toggleSidebar } = useUIStore()
  const isCollapsed = sidebarCollapsed && !mobileOpen

  return (
    <>
      {mobileOpen && (
        <button
          className="fixed inset-x-0 bottom-0 top-16 z-20 bg-ink-950/45 lg:hidden"
          onClick={onClose}
          aria-label="Close navigation"
        />
      )}
      <aside
        className={clsx(
          'fixed bottom-0 left-0 top-16 z-20 flex w-[280px] flex-col border-r border-white/10 bg-ink-950 text-paper-50 transition-transform duration-200 lg:inset-y-0 lg:top-0 lg:translate-x-0 lg:transition-[width]',
          isCollapsed ? 'lg:w-[72px]' : 'lg:w-[248px]',
          mobileOpen ? 'visible translate-x-0' : 'invisible -translate-x-full lg:visible lg:translate-x-0'
        )}
        id="primary-navigation"
        aria-label="Primary navigation"
      >
        <div className="flex h-16 shrink-0 items-center gap-2.5 border-b border-white/8 px-4">
          <div aria-hidden="true" className="flex h-8 w-8 shrink-0 items-center justify-center rounded-sm bg-ledger-500 text-white">
            <BookOpenCheck className="h-4 w-4" />
          </div>
          {!isCollapsed && (
            <div className="min-w-0 flex-1">
              <p className="font-display text-sm font-semibold leading-tight text-paper-50">BizLedger</p>
              <p className="truncate text-[11px] leading-tight text-paper-100/55">Operations workspace</p>
            </div>
          )}
          <button className="ml-auto rounded-sm p-1.5 text-paper-100/65 hover:bg-white/10 lg:hidden" onClick={onClose} aria-label="Close navigation">
            <X className="h-4 w-4" />
          </button>
        </div>

        <nav className="flex-1 overflow-y-auto px-3 pb-4 pt-4" aria-label="Primary">
          {GROUPS.map((group) => (
            <div key={group.title} className="mb-4">
              {!isCollapsed && (
                <p className="mb-1 px-2.5 text-[10px] font-semibold uppercase tracking-[0.08em] text-paper-100/50">
                  {group.title}
                </p>
              )}
              <ul className="space-y-0.5">
                {group.items.map((item) => (
                  <li key={item.to}>
                    <NavLink
                      to={item.to}
                      end={item.to === '/'}
                      onClick={onClose}
                      className={({ isActive }) =>
                        clsx(
                          'flex min-h-9 items-center gap-2.5 border-l-2 border-transparent px-2 text-[13px] font-medium transition-colors',
                          isActive
                            ? 'border-ledger-500 bg-ledger-500/15 text-white'
                            : 'text-paper-100/75 hover:bg-white/5 hover:text-paper-50'
                        )
                      }
                      title={isCollapsed ? item.label : undefined}
                      aria-label={isCollapsed ? item.label : undefined}
                    >
                      <span aria-hidden="true">{item.icon}</span>
                      {!isCollapsed && <span className="truncate">{item.label}</span>}
                    </NavLink>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </nav>

        <div className="hidden border-t border-white/10 p-3 lg:block">
          <button
            onClick={toggleSidebar}
            className="flex min-h-9 w-full items-center gap-2 px-2 text-xs font-medium text-paper-100/65 transition-colors hover:bg-white/5 hover:text-paper-50"
            aria-label={isCollapsed ? 'Expand navigation' : 'Collapse navigation'}
            aria-expanded={!isCollapsed}
          >
            <ChevronsLeft className={clsx('h-4 w-4 shrink-0 transition-transform', isCollapsed && 'rotate-180')} />
            {!isCollapsed && 'Collapse navigation'}
          </button>
        </div>
      </aside>
    </>
  )
}
