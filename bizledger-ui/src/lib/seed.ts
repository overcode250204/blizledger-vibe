import {
  AppNotification,
  AppUser,
  AuditLog,
  Category,
  Invoice,
  InventoryAdjustment,
  InventoryItem,
  Order,
  PaymentEvent,
  Product,
  Role,
  StockReservation,
} from '@/types'
import { genCorrelationId } from './utils'

const iso = (daysAgo: number, hour = 9) => {
  const d = new Date()
  d.setDate(d.getDate() - daysAgo)
  d.setHours(hour, Math.floor(Math.random() * 59), 0, 0)
  return d.toISOString()
}

export const roles: Role[] = [
  { id: 'role_owner', code: 'OWNER', name: 'Owner', description: 'Full tenant control, billing and RBAC', permissions: ['*'], systemDefined: true },
  { id: 'role_finance', code: 'FINANCE', name: 'Finance Manager', description: 'Approve orders, manage invoices', permissions: ['order:approve', 'payment:read', 'payment:write'], systemDefined: false },
  { id: 'role_ops', code: 'OPERATIONS', name: 'Operations', description: 'Manage catalog and inventory', permissions: ['product:write', 'inventory:write'], systemDefined: false },
  { id: 'role_support', code: 'SUPPORT', name: 'Support Agent', description: 'Read-only access across modules', permissions: ['product:read', 'inventory:read', 'order:read', 'payment:read'], systemDefined: false },
]

export const users: AppUser[] = [
  { id: 'usr_001', fullName: 'Minh Tran', email: 'minh.tran@bizledger.io', roleId: 'role_owner', status: 'active', lastLoginAt: iso(0, 8), createdAt: iso(220) },
  { id: 'usr_002', fullName: 'Lan Pham', email: 'lan.pham@bizledger.io', roleId: 'role_finance', status: 'active', lastLoginAt: iso(0, 10), createdAt: iso(180) },
  { id: 'usr_003', fullName: 'Duc Nguyen', email: 'duc.nguyen@bizledger.io', roleId: 'role_ops', status: 'active', lastLoginAt: iso(1), createdAt: iso(150) },
  { id: 'usr_004', fullName: 'Hoa Vo', email: 'hoa.vo@bizledger.io', roleId: 'role_support', status: 'locked', lastLoginAt: iso(14), createdAt: iso(140) },
  { id: 'usr_005', fullName: 'Kiet Le', email: 'kiet.le@bizledger.io', roleId: 'role_ops', status: 'invited', lastLoginAt: null, createdAt: iso(2) },
]

export const categories: Category[] = [
  { id: 'cat_office', name: 'Office Supplies', slug: 'office-supplies', productCount: 4 },
  { id: 'cat_electronics', name: 'Electronics', slug: 'electronics', productCount: 3 },
  { id: 'cat_packaging', name: 'Packaging & Logistics', slug: 'packaging-logistics', productCount: 2 },
]

export const products: Product[] = [
  {
    id: 'prd_001', sku: 'OFC-CHAIR-01', name: 'Ergonomic Task Chair', categoryId: 'cat_office',
    basePrice: 189, currency: 'USD', status: 'active', tags: ['seating', 'ergonomic'],
    pricingTiers: [
      { id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 189 },
      { id: 'pt2', label: 'Wholesale 10+', minQty: 10, unitPrice: 165 },
      { id: 'pt3', label: 'Wholesale 50+', minQty: 50, unitPrice: 142 },
    ],
    indexedAt: iso(0, 7), updatedAt: iso(1),
  },
  {
    id: 'prd_002', sku: 'OFC-DESK-02', name: 'Adjustable Standing Desk', categoryId: 'cat_office',
    basePrice: 349, currency: 'USD', status: 'active', tags: ['desk', 'adjustable'],
    pricingTiers: [
      { id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 349 },
      { id: 'pt2', label: 'Wholesale 10+', minQty: 10, unitPrice: 310 },
    ],
    indexedAt: iso(0, 6), updatedAt: iso(3),
  },
  {
    id: 'prd_003', sku: 'ELE-MON-27', name: '27" 4K Monitor', categoryId: 'cat_electronics',
    basePrice: 429, currency: 'USD', status: 'active', tags: ['display', '4k'],
    pricingTiers: [
      { id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 429 },
      { id: 'pt2', label: 'Wholesale 20+', minQty: 20, unitPrice: 379 },
    ],
    indexedAt: iso(0, 5), updatedAt: iso(0, 5),
  },
  {
    id: 'prd_004', sku: 'ELE-DOCK-TB4', name: 'Thunderbolt 4 Dock', categoryId: 'cat_electronics',
    basePrice: 219, currency: 'USD', status: 'draft', tags: ['dock', 'usb-c'],
    pricingTiers: [{ id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 219 }],
    indexedAt: null, updatedAt: iso(0, 3),
  },
  {
    id: 'prd_005', sku: 'PKG-BOX-M', name: 'Corrugated Shipping Box (M)', categoryId: 'cat_packaging',
    basePrice: 2.4, currency: 'USD', status: 'active', tags: ['packaging'],
    pricingTiers: [
      { id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 2.4 },
      { id: 'pt2', label: 'Bulk 500+', minQty: 500, unitPrice: 1.65 },
      { id: 'pt3', label: 'Bulk 2000+', minQty: 2000, unitPrice: 1.2 },
    ],
    indexedAt: iso(2), updatedAt: iso(5),
  },
  {
    id: 'prd_006', sku: 'OFC-LAMP-LED', name: 'LED Desk Lamp', categoryId: 'cat_office',
    basePrice: 42, currency: 'USD', status: 'inactive', tags: ['lighting'],
    pricingTiers: [{ id: 'pt1', label: 'Retail', minQty: 1, unitPrice: 42 }],
    indexedAt: iso(9), updatedAt: iso(9),
  },
]

export const inventory: InventoryItem[] = [
  { productId: 'prd_001', sku: 'OFC-CHAIR-01', productName: 'Ergonomic Task Chair', onHand: 240, reserved: 18, available: 222, reorderThreshold: 40, version: 14, warehouse: 'WH-SGN-01', updatedAt: iso(0, 6) },
  { productId: 'prd_002', sku: 'OFC-DESK-02', productName: 'Adjustable Standing Desk', onHand: 36, reserved: 12, available: 24, reorderThreshold: 30, version: 22, warehouse: 'WH-SGN-01', updatedAt: iso(0, 5) },
  { productId: 'prd_003', sku: 'ELE-MON-27', productName: '27" 4K Monitor', onHand: 58, reserved: 6, available: 52, reorderThreshold: 25, version: 9, warehouse: 'WH-HAN-02', updatedAt: iso(0, 4) },
  { productId: 'prd_004', sku: 'ELE-DOCK-TB4', productName: 'Thunderbolt 4 Dock', onHand: 12, reserved: 0, available: 12, reorderThreshold: 20, version: 3, warehouse: 'WH-HAN-02', updatedAt: iso(1) },
  { productId: 'prd_005', sku: 'PKG-BOX-M', productName: 'Corrugated Shipping Box (M)', onHand: 8400, reserved: 500, available: 7900, reorderThreshold: 1000, version: 41, warehouse: 'WH-SGN-01', updatedAt: iso(0, 3) },
  { productId: 'prd_006', sku: 'OFC-LAMP-LED', productName: 'LED Desk Lamp', onHand: 4, reserved: 0, available: 4, reorderThreshold: 15, version: 7, warehouse: 'WH-SGN-01', updatedAt: iso(4) },
]

export const reservations: StockReservation[] = [
  { id: 'rsv_001', productId: 'prd_002', sku: 'OFC-DESK-02', qty: 12, orderId: 'ord_1042', status: 'active', ttlSeconds: 900, createdAt: iso(0, 8), expiresAt: iso(-0.01) },
  { id: 'rsv_002', productId: 'prd_003', sku: 'ELE-MON-27', qty: 6, orderId: 'ord_1041', status: 'active', ttlSeconds: 900, createdAt: iso(0, 7), expiresAt: iso(-0.01) },
  { id: 'rsv_003', productId: 'prd_001', sku: 'OFC-CHAIR-01', qty: 18, orderId: 'ord_1040', status: 'active', ttlSeconds: 1800, createdAt: iso(0, 6), expiresAt: iso(-0.02) },
  { id: 'rsv_004', productId: 'prd_005', sku: 'PKG-BOX-M', qty: 500, orderId: 'ord_1038', status: 'released', ttlSeconds: 900, createdAt: iso(2), expiresAt: iso(2) },
  { id: 'rsv_005', productId: 'prd_002', sku: 'OFC-DESK-02', qty: 4, orderId: 'ord_1030', status: 'expired', ttlSeconds: 600, createdAt: iso(5), expiresAt: iso(5) },
]

export const adjustments: InventoryAdjustment[] = [
  { id: 'adj_001', productId: 'prd_006', sku: 'OFC-LAMP-LED', delta: -6, reason: 'damage', actor: 'Duc Nguyen', createdAt: iso(4) },
  { id: 'adj_002', productId: 'prd_004', sku: 'ELE-DOCK-TB4', delta: +40, reason: 'restock', actor: 'Duc Nguyen', createdAt: iso(6) },
  { id: 'adj_003', productId: 'prd_001', sku: 'OFC-CHAIR-01', delta: -2, reason: 'cycle_count', actor: 'Kiet Le', createdAt: iso(1) },
]

function buildSaga(status: Order['status']) {
  const base = [
    { step: 'Product verification', service: 'catalog-service-java', status: 'completed' as const, at: iso(1, 8) },
    { step: 'Order committed (PENDING_APPROVAL)', service: 'order-service-java', status: 'completed' as const, at: iso(1, 8) },
    { step: 'Stock reserved (Optimistic Lock)', service: 'inventory-service-java', status: 'completed' as const, at: iso(1, 9) },
  ]
  if (status === 'DRAFT') return base.slice(0, 1).map((s, i) => (i === 0 ? { ...s, status: 'completed' as const } : s))
  if (status === 'PENDING_APPROVAL') return base
  if (status === 'CANCELLED')
    return [...base, { step: 'Compensating: stock released', service: 'inventory-service-java', status: 'compensated' as const, at: iso(1, 10) }]
  return [
    ...base,
    { step: 'Manager approval', service: 'order-service-java', status: 'completed' as const, at: iso(1, 10) },
    { step: 'Invoice generated', service: 'billing-service-dotnet', status: status === 'COMPLETED' ? ('completed' as const) : ('in_progress' as const), at: status === 'COMPLETED' ? iso(1, 11) : null },
  ]
}

export const orders: Order[] = [
  {
    id: 'ord_1042', code: 'BL-1042', customerName: 'Northwind Traders', status: 'PENDING_APPROVAL', totalValue: 3720, currency: 'USD',
    lineItems: [{ productId: 'prd_002', sku: 'OFC-DESK-02', name: 'Adjustable Standing Desk', qty: 12, unitPrice: 310 }],
    saga: buildSaga('PENDING_APPROVAL'), correlationId: genCorrelationId(), requiresApproval: true, createdAt: iso(0, 8), updatedAt: iso(0, 9),
  },
  {
    id: 'ord_1041', code: 'BL-1041', customerName: 'Aurora Retail Co.', status: 'PENDING_APPROVAL', totalValue: 2274, currency: 'USD',
    lineItems: [{ productId: 'prd_003', sku: 'ELE-MON-27', name: '27" 4K Monitor', qty: 6, unitPrice: 379 }],
    saga: buildSaga('PENDING_APPROVAL'), correlationId: genCorrelationId(), requiresApproval: true, createdAt: iso(0, 7), updatedAt: iso(0, 7),
  },
  {
    id: 'ord_1040', code: 'BL-1040', customerName: 'Highland Furnishing', status: 'APPROVED', totalValue: 2970, currency: 'USD',
    lineItems: [{ productId: 'prd_001', sku: 'OFC-CHAIR-01', name: 'Ergonomic Task Chair', qty: 18, unitPrice: 165 }],
    saga: buildSaga('APPROVED'), correlationId: genCorrelationId(), requiresApproval: true, createdAt: iso(0, 6), updatedAt: iso(0, 6),
  },
  {
    id: 'ord_1039', code: 'BL-1039', customerName: 'Delta Logistics', status: 'COMPLETED', totalValue: 825, currency: 'USD',
    lineItems: [{ productId: 'prd_005', sku: 'PKG-BOX-M', name: 'Corrugated Shipping Box (M)', qty: 500, unitPrice: 1.65 }],
    saga: buildSaga('COMPLETED'), correlationId: genCorrelationId(), requiresApproval: false, createdAt: iso(2, 9), updatedAt: iso(2, 11),
  },
  {
    id: 'ord_1038', code: 'BL-1038', customerName: 'Metro Coworking', status: 'CANCELLED', totalValue: 1245, currency: 'USD',
    lineItems: [{ productId: 'prd_005', sku: 'PKG-BOX-M', name: 'Corrugated Shipping Box (M)', qty: 500, unitPrice: 2.4 }],
    saga: buildSaga('CANCELLED'), correlationId: genCorrelationId(), requiresApproval: false, createdAt: iso(3, 9), updatedAt: iso(3, 10),
  },
  {
    id: 'ord_1037', code: 'BL-1037', customerName: 'Northwind Traders', status: 'DRAFT', totalValue: 429, currency: 'USD',
    lineItems: [{ productId: 'prd_003', sku: 'ELE-MON-27', name: '27" 4K Monitor', qty: 1, unitPrice: 429 }],
    saga: buildSaga('DRAFT'), correlationId: genCorrelationId(), requiresApproval: false, createdAt: iso(0, 10), updatedAt: iso(0, 10),
  },
  {
    id: 'ord_1030', code: 'BL-1030', customerName: 'Bright Office Ltd.', status: 'COMPLETED', totalValue: 6580, currency: 'USD',
    lineItems: [{ productId: 'prd_001', sku: 'OFC-CHAIR-01', name: 'Ergonomic Task Chair', qty: 40, unitPrice: 142 }],
    saga: buildSaga('COMPLETED'), correlationId: genCorrelationId(), requiresApproval: true, createdAt: iso(6, 9), updatedAt: iso(6, 13),
  },
]

export const invoices: Invoice[] = [
  { id: 'inv_9001', number: 'INV-2026-9001', orderId: 'ord_1039', orderCode: 'BL-1039', customerName: 'Delta Logistics', amount: 825, currency: 'USD', status: 'paid', issuedAt: iso(2, 11), dueAt: iso(-12), paidAt: iso(2, 12) },
  { id: 'inv_9002', number: 'INV-2026-9002', orderId: 'ord_1030', orderCode: 'BL-1030', customerName: 'Bright Office Ltd.', amount: 6580, currency: 'USD', status: 'paid', issuedAt: iso(6, 13), dueAt: iso(-8), paidAt: iso(5, 9) },
  { id: 'inv_9003', number: 'INV-2026-9003', orderId: 'ord_1040', orderCode: 'BL-1040', customerName: 'Highland Furnishing', amount: 2970, currency: 'USD', status: 'issued', issuedAt: iso(0, 6), dueAt: iso(-13), paidAt: null },
  { id: 'inv_9004', number: 'INV-2026-9004', orderId: 'ord_1038', orderCode: 'BL-1038', customerName: 'Metro Coworking', amount: 1245, currency: 'USD', status: 'void', issuedAt: iso(3, 9), dueAt: iso(-4), paidAt: null },
  { id: 'inv_9005', number: 'INV-2026-9005', orderId: 'ord_1030', orderCode: 'BL-1030', customerName: 'Bright Office Ltd.', amount: 340, currency: 'USD', status: 'overdue', issuedAt: iso(20), dueAt: iso(6), paidAt: null },
]

export const payments: PaymentEvent[] = [
  { id: 'pay_001', invoiceId: 'inv_9001', provider: 'mock-gateway', idempotencyKey: 'idem_7f2a1c', status: 'succeeded', amount: 825, createdAt: iso(2, 12) },
  { id: 'pay_002', invoiceId: 'inv_9002', provider: 'mock-gateway', idempotencyKey: 'idem_a91be2', status: 'succeeded', amount: 6580, createdAt: iso(5, 9) },
  { id: 'pay_003', invoiceId: 'inv_9002', provider: 'mock-gateway', idempotencyKey: 'idem_a91be2', status: 'duplicate_ignored', amount: 6580, createdAt: iso(5, 9) },
  { id: 'pay_004', invoiceId: 'inv_9005', provider: 'mock-gateway', idempotencyKey: 'idem_c04dd9', status: 'failed', amount: 340, createdAt: iso(6) },
]

export const auditLogs: AuditLog[] = [
  { id: 'aud_001', actor: 'Lan Pham', tenantKey: 'tn_bizledger', action: 'order.approve', entityType: 'Order', entityId: 'ord_1040', correlationId: 'trc-9f1a-22bd-71ca', before: { status: 'PENDING_APPROVAL' }, after: { status: 'APPROVED' }, createdAt: iso(0, 6) },
  { id: 'aud_002', actor: 'Duc Nguyen', tenantKey: 'tn_bizledger', action: 'inventory.adjust', entityType: 'InventoryItem', entityId: 'prd_006', correlationId: 'trc-11cd-88fe-0091', before: { onHand: 10 }, after: { onHand: 4 }, createdAt: iso(4) },
  { id: 'aud_003', actor: 'Minh Tran', tenantKey: 'tn_bizledger', action: 'user.lock', entityType: 'User', entityId: 'usr_004', correlationId: 'trc-4471-a02c-bb10', before: { status: 'active' }, after: { status: 'locked' }, createdAt: iso(14) },
  { id: 'aud_004', actor: 'System', tenantKey: 'tn_bizledger', action: 'payment.webhook.received', entityType: 'PaymentEvent', entityId: 'pay_003', correlationId: 'trc-cc02-5f10-3aa9', before: null, after: { status: 'duplicate_ignored' }, createdAt: iso(5, 9) },
  { id: 'aud_005', actor: 'Kiet Le', tenantKey: 'tn_bizledger', action: 'product.deactivate', entityType: 'Product', entityId: 'prd_006', correlationId: 'trc-0a91-77dd-1201', before: { status: 'active' }, after: { status: 'inactive' }, createdAt: iso(9) },
  { id: 'aud_006', actor: 'Minh Tran', tenantKey: 'tn_bizledger', action: 'role.permissions.update', entityType: 'Role', entityId: 'role_ops', correlationId: 'trc-5511-90aa-2244', before: { permissions: ['catalog.write'] }, after: { permissions: ['catalog.write', 'inventory.write'] }, createdAt: iso(20) },
]

export const notifications: AppNotification[] = [
  { id: 'ntf_001', title: 'Approval required', message: 'Order BL-1042 needs manager approval before fulfillment.', severity: 'warning', read: false, createdAt: iso(0, 9) },
  { id: 'ntf_002', title: 'Low stock', message: 'LED Desk Lamp fell below the reorder threshold (4 of 15).', severity: 'critical', read: false, createdAt: iso(4) },
  { id: 'ntf_003', title: 'Payment received', message: 'Invoice INV-2026-9001 was paid in full.', severity: 'info', read: true, createdAt: iso(2, 12) },
  { id: 'ntf_004', title: 'Reservation expiring', message: 'Reservation rsv_001 for OFC-DESK-02 expires in 4 minutes.', severity: 'warning', read: false, createdAt: iso(0, 8) },
  { id: 'ntf_005', title: 'Reconciliation completed', message: 'Nightly ledger-to-bank reconciliation finished with 0 mismatches.', severity: 'info', read: true, createdAt: iso(1, 2) },
]

export const revenueTrend = Array.from({ length: 14 }).map((_, i) => {
  const day = 13 - i
  const base = 4200 + Math.sin(i / 2) * 900 + i * 60
  return {
    date: iso(day).slice(0, 10),
    revenue: Math.round(base + (Math.random() - 0.5) * 400),
    orders: Math.round(8 + Math.sin(i / 1.7) * 3 + Math.random() * 2),
  }
})
