// ==== Shared ====
export type TraceSpan = {
  service: string
  port: number
  ok: boolean
  durationMs: number
}
export type TraceContext = {
  correlationId: string
  spans: TraceSpan[]
  source?: 'LIVE' | 'MOCK' | 'UNAVAILABLE'
}

// ==== Module 1: Identity, Tenant & RBAC ====
export type Role = {
  id: string
  code: string
  name: string
  description: string
  permissions: string[]
  systemDefined: boolean
}

export type PageResult<T> = {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export type UserStatus = 'active' | 'locked' | 'invited'
export type AppUser = {
  id: string
  fullName: string
  email: string
  roleId: string
  status: UserStatus
  lastLoginAt: string | null
  createdAt: string
}

// ==== Module 2: Catalog & Pricing ====
export type Category = {
  id: string
  name: string
  slug: string
  productCount: number
}

export type PricingTier = {
  id: string
  label: string
  minQty: number
  unitPrice: number
}

export type ProductStatus = 'active' | 'inactive' | 'draft'
export type Product = {
  id: string
  sku: string
  name: string
  categoryId: string
  basePrice: number
  currency: string
  status: ProductStatus
  tags: string[]
  pricingTiers: PricingTier[]
  indexedAt: string | null // Elasticsearch sync marker
  updatedAt: string
}

// ==== Module 3: Inventory ====
export type InventoryItem = {
  productId: string
  sku: string
  productName: string
  onHand: number
  reserved: number
  available: number
  reorderThreshold: number
  version: number // optimistic locking token
  warehouse: string
  updatedAt: string
}

export type ReservationStatus = 'active' | 'released' | 'expired'
export type StockReservation = {
  id: string
  productId: string
  sku: string
  qty: number
  orderId: string | null
  status: ReservationStatus
  ttlSeconds: number
  createdAt: string
  expiresAt: string
}

export type InventoryAdjustment = {
  id: string
  productId: string
  sku: string
  delta: number
  reason: 'cycle_count' | 'damage' | 'restock' | 'correction'
  actor: string
  createdAt: string
}

// ==== Module 4: Orders ====
export type OrderStatus =
  | 'DRAFT'
  | 'PENDING_APPROVAL'
  | 'APPROVED_PENDING_INVENTORY'
  | 'APPROVED'
  | 'PAYMENT_FAILED'
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'FULFILLING'
  | 'COMPLETED'
  | 'APPROVAL_FAILED'
  | 'REFUNDED'
  | 'CANCELLED'

export type OrderLineItem = {
  productId: string
  sku: string
  name: string
  qty: number
  unitPrice: number
}

export type SagaStep = {
  step: string
  service: string
  status: 'completed' | 'in_progress' | 'pending' | 'compensated' | 'failed'
  at: string | null
}

export type Order = {
  id: string
  code: string
  customerName: string
  status: OrderStatus
  totalValue: number
  currency: string
  lineItems: OrderLineItem[]
  saga: SagaStep[]
  correlationId: string
  requiresApproval: boolean
  approvalLevel?: number
  requiredApprovals?: number
  requiredApprovalRoles?: string[]
  approvals?: { level: number; approverUserId: string; approverRole: string; approvedAt: string }[]
  history?: { fromStatus: string | null; toStatus: string; reason: string; changedBy: string | null; changedAt: string }[]
  createdAt: string
  updatedAt: string
}

// ==== Module 5: Billing & Payments ====
export type InvoiceStatus = 'draft' | 'issued' | 'paid' | 'overdue' | 'void'
export type Invoice = {
  id: string
  number: string
  orderId: string
  orderCode: string
  customerName: string
  amount: number
  currency: string
  status: InvoiceStatus
  issuedAt: string
  dueAt: string
  paidAt: string | null
}

export type PaymentEvent = {
  id: string
  invoiceId: string
  provider: string
  idempotencyKey: string
  status: 'created' | 'succeeded' | 'failed' | 'duplicate_ignored'
  amount: number
  createdAt: string
}

// ==== Module 6: Audit ====
export type AuditLog = {
  id: string
  actor: string
  tenantKey: string
  action: string
  entityType: string
  entityId: string
  correlationId: string
  before: Record<string, unknown> | null
  after: Record<string, unknown> | null
  createdAt: string
}

// ==== Module 7: Notifications & Reports ====
export type NotificationSeverity = 'info' | 'warning' | 'critical'
export type AppNotification = {
  id: string
  title: string
  message: string
  severity: NotificationSeverity
  read: boolean
  createdAt: string
}

export type DashboardMetrics = {
  revenueToday: { currency: string; amount: number }[]
  revenueTrend: { date: string; currency: string; revenue: number; orders: number }[]
  ordersByStatus: { status: OrderStatus; count: number }[]
  lowStockCount: number | null
  pendingApprovals: number
  activeReservations: number | null
  p95LatencyMs: number | null
  tracesLast24h: number | null
  from: string
  to: string
  dataAsOf: string | null
  unavailableMetrics: string[]
}

export type Tenant = {
  id: string
  name: string
  plan: 'Starter' | 'Growth' | 'Enterprise'
}

export type SessionUser = {
  id: string
  fullName: string
  email: string
  role: string
  tenant: Tenant
  permissions?: string[]
}
