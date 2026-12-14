import { lazy, Suspense, useEffect } from 'react'
import { Routes, Route } from 'react-router-dom'
import { useAuthStore } from '@/store/authStore'
import AppLayout from '@/components/layout/AppLayout'

const Login = lazy(() => import('@/pages/auth/Login'))
const Dashboard = lazy(() => import('@/pages/dashboard/Dashboard'))
const Users = lazy(() => import('@/pages/identity/Users'))
const Roles = lazy(() => import('@/pages/identity/Roles'))
const Products = lazy(() => import('@/pages/catalog/Products'))
const Categories = lazy(() => import('@/pages/catalog/Categories'))
const Inventory = lazy(() => import('@/pages/inventory/Inventory'))
const Orders = lazy(() => import('@/pages/orders/Orders'))
const OrderDetail = lazy(() => import('@/pages/orders/OrderDetail'))
const Invoices = lazy(() => import('@/pages/billing/Invoices'))
const AuditLogs = lazy(() => import('@/pages/audit/AuditLogs'))
const Notifications = lazy(() => import('@/pages/notifications/Notifications'))
const RealtimeHub = lazy(() => import('@/pages/realtime/RealtimeHub'))
const SecurityCenter = lazy(() => import('@/pages/security/SecurityCenter'))
const PlatformHealth = lazy(() => import('@/pages/platform/PlatformHealth'))
const SearchIntelligence = lazy(() => import('@/pages/search/SearchIntelligence'))
const Compliance = lazy(() => import('@/pages/compliance/Compliance'))
const Subscriptions = lazy(() => import('@/pages/billing/Subscriptions'))

export default function App() {
  const { initialize, loading } = useAuthStore()

  useEffect(() => {
    initialize()
  }, [initialize])

  if (loading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-paper-50 dark:bg-ink-950">
        <div className="h-8 w-8 animate-spin rounded-full border-4 border-ledger-500 border-t-transparent" />
      </div>
    )
  }

  return (
    <Suspense fallback={
      <div role="status" className="flex min-h-[50vh] items-center justify-center bg-paper-50 dark:bg-ink-950">
        <span className="sr-only">Loading page</span>
        <div className="h-8 w-8 animate-spin rounded-full border-4 border-ledger-500 border-t-transparent" />
      </div>
    }>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route element={<AppLayout />}>
          <Route path="/" element={<Dashboard />} />
          <Route path="/users" element={<Users />} />
          <Route path="/roles" element={<Roles />} />
          <Route path="/products" element={<Products />} />
          <Route path="/categories" element={<Categories />} />
          <Route path="/inventory" element={<Inventory />} />
          <Route path="/orders" element={<Orders />} />
          <Route path="/orders/:id" element={<OrderDetail />} />
          <Route path="/invoices" element={<Invoices />} />
          <Route path="/audit-logs" element={<AuditLogs />} />
          <Route path="/notifications" element={<Notifications />} />
          <Route path="/realtime" element={<RealtimeHub />} />
          <Route path="/security" element={<SecurityCenter />} />
          <Route path="/platform" element={<PlatformHealth />} />
          <Route path="/search-intel" element={<SearchIntelligence />} />
          <Route path="/compliance" element={<Compliance />} />
          <Route path="/subscriptions" element={<Subscriptions />} />
        </Route>
      </Routes>
    </Suspense>
  )
}
