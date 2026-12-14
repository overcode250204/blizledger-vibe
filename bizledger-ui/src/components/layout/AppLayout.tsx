import { useEffect, useState } from 'react'
import { Outlet, Navigate } from 'react-router-dom'
import Sidebar from './Sidebar'
import Topbar from './Topbar'
import ToastContainer from '@/components/ui/Toast'
import { useAuthStore } from '@/store/authStore'
import { useUIStore } from '@/store/uiStore'

export default function AppLayout() {
  const { user } = useAuthStore()
  const { sidebarCollapsed } = useUIStore()
  const [mobileNavOpen, setMobileNavOpen] = useState(false)

  useEffect(() => {
    if (!mobileNavOpen) return
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMobileNavOpen(false)
    }
    document.addEventListener('keydown', closeOnEscape)
    return () => document.removeEventListener('keydown', closeOnEscape)
  }, [mobileNavOpen])

  if (!user) return <Navigate to="/login" replace />

  return (
    <div className="min-h-screen bg-paper-50" style={{ '--sidebar-width': sidebarCollapsed ? '72px' : '248px' } as React.CSSProperties}>
      <Sidebar mobileOpen={mobileNavOpen} onClose={() => setMobileNavOpen(false)} />
      <Topbar mobileNavOpen={mobileNavOpen} onOpenMenu={() => setMobileNavOpen(true)} />
      <main
        className="app-main min-h-screen pt-16 transition-[margin] duration-200"
      >
        <div className="mx-auto w-full max-w-[1440px] px-4 py-6 sm:px-6 lg:px-8 lg:py-7">
          <Outlet />
        </div>
      </main>
      <ToastContainer />
    </div>
  )
}
