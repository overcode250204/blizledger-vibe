import {
  AppNotification,
  AppUser,
  AuditLog,
  Category,
  DashboardMetrics,
  Invoice,
  InventoryAdjustment,
  InventoryItem,
  Order,
  PageResult,
  PaymentEvent,
  Product,
  Role,
  StockReservation,
  TraceContext,
} from '@/types'
import * as seed from './seed'
import { delay, genCorrelationId, genId } from './utils'

// In-memory mutable state, cloned from seed so the app behaves like a real backend across the session.
const state = {
  roles: [...seed.roles],
  users: [...seed.users],
  categories: [...seed.categories],
  products: [...seed.products],
  inventory: [...seed.inventory],
  reservations: [...seed.reservations],
  adjustments: [...seed.adjustments],
  orders: [...seed.orders],
  invoices: [...seed.invoices],
  payments: [...seed.payments],
  auditLogs: [...seed.auditLogs],
  notifications: [...seed.notifications],
}

const SERVICES: Record<string, number> = {
  'api-gateway': 8080,
  'identity-service-java': 8081,
  'catalog-service-java': 8082,
  'inventory-service-java': 8083,
  'order-service-java': 8084,
  'billing-service-dotnet': 8085,
  'audit-service-java': 8086,
}

/** Simulates FR-INF-002: every call is stamped with a correlation id and a synthetic span trace. */
function withTrace(services: string[]): TraceContext {
  return {
    correlationId: genCorrelationId(),
    spans: services.map((s) => ({
      service: s,
      port: SERVICES[s] ?? 8080,
      ok: true,
      durationMs: Math.round(12 + Math.random() * 90),
    })),
  }
}

function pushAudit(entry: Omit<AuditLog, 'id' | 'createdAt' | 'tenantKey'>) {
  state.auditLogs = [
    { id: genId('aud'), tenantKey: 'tn_bizledger', createdAt: new Date().toISOString(), ...entry },
    ...state.auditLogs,
  ]
}

// ---------------------------------------------------------------------------
// Dual-Mode REST API Client Hook
// ---------------------------------------------------------------------------
const DEFAULT_GATEWAY_URL = 'http://localhost:8080'

function getGatewayUrl(): string {
  return (import.meta.env.VITE_GATEWAY_URL || DEFAULT_GATEWAY_URL).replace(/\/+$/, '')
}

let accessToken: string | null = null

export function setAccessToken(token: string | null) {
  accessToken = token
}

export interface AuthResponse {
  accessToken: string | null
  tokenType: string | null
  userId: string | null
  tenantId: string | null
  email: string | null
  fullName: string | null
  roles: string[]
  permissions: string[]
  mfaRequired?: boolean
  mfaChallengeId?: string | null
  mfaExpiresAt?: string | null
}

export interface MeResponse {
  userId: string
  tenantId: string
  email: string
  roles: string[]
  permissions: string[]
}

export function isRealBeEnabled(): boolean {
  return localStorage.getItem('USE_REAL_BE') !== 'false'
}

export function setRealBeEnabled(enabled: boolean) {
  localStorage.setItem('USE_REAL_BE', enabled ? 'true' : 'false')
}

function getHeaders(tenantId?: string): Record<string, string> {
  const token = accessToken || ''
  const activeTenantId = tenantId || localStorage.getItem('tenant_id') || '00000000-0000-0000-0000-000000000000'
  return {
    'Content-Type': 'application/json',
    'X-Tenant-Id': activeTenantId,
    ...(token ? { 'Authorization': `Bearer ${token}` } : {})
  }
}

let refreshInFlight: Promise<AuthResponse | null> | null = null

function refreshAccessToken(): Promise<AuthResponse | null> {
  if (!refreshInFlight) {
    const refresh = async () => {
      try {
        const response = await fetch(`${getGatewayUrl()}/identity-service/api/v1/auth/refresh-token`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          credentials: 'include',
        })
        if (!response.ok) return null
        const result = await response.json()
        const auth = result?.data as AuthResponse | undefined
        if (!auth?.accessToken || !auth.tenantId) return null
        setAccessToken(auth.accessToken)
        localStorage.setItem('tenant_id', auth.tenantId)
        return auth
      } catch {
        return null
      }
    }
    const lockManager = typeof navigator === 'undefined' ? undefined : navigator.locks
    const refreshPromise = lockManager
      ? lockManager.request<Promise<AuthResponse | null>>(
          'bizledger-auth-refresh',
          { mode: 'exclusive' },
          refresh,
        ).then((result) => result).catch(() => refresh())
      : refresh()
    refreshInFlight = refreshPromise.finally(() => {
      refreshInFlight = null
    })
  }
  return refreshInFlight ?? Promise.resolve(null)
}

async function requestRealBe<T>(
  method: string,
  path: string,
  body?: unknown,
  tenantId?: string,
  credentials?: RequestCredentials,
  responseObserver?: (response: Response) => void,
): Promise<T> {
  let prefixedPath = path
  if (path.startsWith('/api/v1/auth') || path.startsWith('/api/v1/users') || path.startsWith('/api/v1/roles') || path.startsWith('/api/v1/mfa') || path.startsWith('/api/v1/api-keys') || path.startsWith('/api/v1/rate-limit')) {
    prefixedPath = `/identity-service${path}`
  } else if (path.startsWith('/api/v1/products') || path.startsWith('/api/v1/categories') || path.startsWith('/api/v1/search')) {
    prefixedPath = `/catalog-service${path}`
  } else if (path.startsWith('/api/v1/inventory')) {
    prefixedPath = `/inventory-service${path}`
  } else if (path.startsWith('/api/v1/orders')) {
    prefixedPath = `/order-service${path}`
  } else if (path.startsWith('/api/v1/payments') || path.startsWith('/api/v1/invoices') || path.startsWith('/api/v1/subscriptions')) {
    prefixedPath = `/payment-service${path}`
  } else if (path.startsWith('/api/v1/audit-logs')) {
    prefixedPath = `/audit-service${path}`
  } else if (path.startsWith('/hubs')) {
    prefixedPath = `/notification-service${path}`
  } else if (path.startsWith('/api/v1/reports')) {
    prefixedPath = `/reporting-service${path}`
  } else if (path.startsWith('/api/v1/jobs')) {
    prefixedPath = `/reporting-service${path}`
  }

  const url = `${getGatewayUrl()}${prefixedPath}`
  const options: RequestInit = {
    method,
    headers: getHeaders(tenantId),
    body: body ? JSON.stringify(body) : undefined,
    credentials: credentials ?? 'include',
  }
  let response = await fetch(url, options)
  responseObserver?.(response)
  const endpoint = path.split('?')[0]
  const mayRefresh = response.status === 401 && ![
    '/api/v1/auth/login',
    '/api/v1/auth/mfa/challenge/verify',
    '/api/v1/auth/register-tenant',
    '/api/v1/auth/refresh-token',
    '/api/v1/auth/logout',
    '/api/v1/mfa/verify',
    '/api/v1/mfa/disable',
  ].includes(endpoint)
  if (mayRefresh && await refreshAccessToken()) {
    response = await fetch(url, { ...options, headers: getHeaders(tenantId) })
    responseObserver?.(response)
  }

  if (response.status === 204) {
    return undefined as unknown as T
  }

  const result = await response.json()
  if (!response.ok) {
    throw new Error(result?.message || result?.detail || `HTTP error! status: ${response.status}`)
  }

  return result.data as T
}

async function downloadRealBe(path: string, fallbackFileName: string, exportPassword: string): Promise<{ blob: Blob; fileName: string; correlationId: string }> {
  const url = `${getGatewayUrl()}/reporting-service${path}`
  const headers = { ...getHeaders(), Accept: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 'X-Export-Password': exportPassword }
  const options: RequestInit = { method: 'GET', headers, credentials: 'include' }
  let response = await fetch(url, options)
  if (response.status === 401 && await refreshAccessToken()) {
    response = await fetch(url, { ...options, headers: { ...getHeaders(), Accept: headers.Accept } })
  }
  if (!response.ok) {
    let message = `HTTP error! status: ${response.status}`
    try {
      const result = await response.json()
      message = result?.message || message
    } catch { /* Error response may not contain JSON. */ }
    throw new Error(message)
  }
  const disposition = response.headers.get('content-disposition') || ''
  const fileName = disposition.match(/filename="?([^";]+)"?/i)?.[1] || fallbackFileName
  return {
    blob: await response.blob(),
    fileName,
    correlationId: response.headers.get('x-correlation-id') || response.headers.get('x-trace-id') || 'not-provided',
  }
}

function saveBrowserDownload(blob: Blob, fileName: string) {
  const objectUrl = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = objectUrl
  anchor.download = fileName
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), 0)
}

async function downloadAuditNdjson(): Promise<void> {
  const url = `${getGatewayUrl()}/audit-service/api/v1/audit-logs/export`
  const options: RequestInit = {
    method: 'GET',
    headers: { ...getHeaders(), Accept: 'application/x-ndjson' },
    credentials: 'include',
  }
  let response = await fetch(url, options)
  if (response.status === 401 && await refreshAccessToken()) {
    response = await fetch(url, { ...options, headers: { ...getHeaders(), Accept: 'application/x-ndjson' } })
  }
  if (!response.ok) {
    let message = `HTTP error! status: ${response.status}`
    try {
      const result = await response.json()
      message = result?.message || message
    } catch { /* Error response may not contain JSON. */ }
    throw new Error(message)
  }
  const disposition = response.headers.get('content-disposition') || ''
  const fileName = disposition.match(/filename="?([^";]+)"?/i)?.[1] || 'audit-logs.ndjson'
  saveBrowserDownload(await response.blob(), fileName)
}

// ---------------------------------------------------------------------------
// Module 1 — Identity, Tenant & RBAC (port 8081)
// ---------------------------------------------------------------------------
export const identityApi = {
  async createSsoChallenge(provider: string): Promise<{
    state: string;
    nonce: string;
    expiresAt: string;
    clientId: string;
    authorizationUri: string;
    redirectUri: string;
  }> {
    return requestRealBe(
      'GET',
      '/api/v1/auth/sso/' + encodeURIComponent(provider) + '/authorize',
      undefined,
      undefined,
      'include',
    )
  },
  async ssoLogin(
    provider: string,
    code: string,
    state: string,
    nonce: string,
    codeVerifier: string,
  ): Promise<AuthResponse> {
    return requestRealBe<AuthResponse>(
      'POST',
      '/api/v1/auth/sso/' + encodeURIComponent(provider) + '/callback',
      { provider, code, state, nonce, codeVerifier },
      undefined,
      'include',
    )
  },
  async login(email: string, password?: string): Promise<AuthResponse> {
    if (isRealBeEnabled()) {
      if (!password) throw new Error('Password is required')
      return requestRealBe<AuthResponse>('POST', '/api/v1/auth/login', { email, password })
    }
    const mockUser = state.users.find((u) => u.email === email) || state.users[0]
    return delay({
      accessToken: 'mock_jwt_token',
      tokenType: 'Bearer',
      userId: mockUser.id,
      tenantId: 'tn_bizledger',
      email: mockUser.email,
      fullName: mockUser.fullName,
      roles: ['Owner'],
      permissions: ['*'],
      mfaRequired: false,
      mfaChallengeId: null,
      mfaExpiresAt: null,
    }, 450)
  },
  async verifyLoginMfa(challengeId: string, code: string): Promise<AuthResponse> {
    return requestRealBe<AuthResponse>('POST', '/api/v1/auth/mfa/challenge/verify', { challengeId, code })
  },
  async refresh(): Promise<AuthResponse> {
    const auth = await refreshAccessToken()
    if (!auth) throw new Error('Your session has expired. Please sign in again.')
    return auth
  },
  async logout(): Promise<void> {
    if (isRealBeEnabled()) {
      await requestRealBe<void>('POST', '/api/v1/auth/logout')
    }
  },
  async registerTenant(businessName: string, email: string, password?: string): Promise<AuthResponse> {
    if (isRealBeEnabled()) {
      if (!password) throw new Error('Password is required')
      return requestRealBe<AuthResponse>('POST', '/api/v1/auth/register-tenant', { businessName, email, password })
    }
    return delay({
      accessToken: 'mock_jwt_token',
      tokenType: 'Bearer',
      userId: 'usr_new',
      tenantId: 'tn_new',
      email: email,
      fullName: 'Owner Name',
      roles: ['Owner'],
      permissions: ['*'],
      mfaRequired: false,
      mfaChallengeId: null,
      mfaExpiresAt: null,
    }, 550)
  },
  async me(): Promise<MeResponse> {
    if (isRealBeEnabled()) {
      return requestRealBe<MeResponse>('GET', '/api/v1/auth/me')
    }
    return delay({
      userId: 'usr_001',
      tenantId: 'tn_bizledger',
      email: 'minh.tran@bizledger.io',
      roles: ['Owner'],
      permissions: ['*']
    }, 200)
  },
  async listUsers(page = 0, size = 6): Promise<PageResult<AppUser>> {
    if (isRealBeEnabled()) return requestRealBe<PageResult<AppUser>>('GET', `/api/v1/users?page=${page}&size=${size}`)
    const start = page * size
    const content = state.users.slice(start, start + size)
    return delay({ content, page, size, totalElements: state.users.length, totalPages: Math.ceil(state.users.length / size) }, 300)
  },
  async listRoles(): Promise<Role[]> {
    if (isRealBeEnabled()) return requestRealBe<Role[]>('GET', '/api/v1/roles')
    return delay([...state.roles], 200)
  },
  async createUser(input: { fullName: string; email: string; initialPassword: string; roleId: string }): Promise<AppUser> {
    if (isRealBeEnabled()) return requestRealBe<AppUser>('POST', '/api/v1/users', input)
    const user: AppUser = {
      id: genId('usr'),
      fullName: input.fullName,
      email: input.email,
      roleId: input.roleId,
      status: 'active',
      lastLoginAt: null,
      createdAt: new Date().toISOString(),
    }
    state.users = [user, ...state.users]
    pushAudit({ actor: 'Minh Tran', action: 'user.provision', entityType: 'User', entityId: user.id, correlationId: genCorrelationId(), before: null, after: { email: user.email, roleId: user.roleId } })
    return delay(user, 400)
  },
  async updateUser(id: string, input: { fullName: string; email: string; roleId: string }): Promise<AppUser> {
    if (isRealBeEnabled()) return requestRealBe<AppUser>('PUT', `/api/v1/users/${id}`, input)
    state.users = state.users.map((user) => user.id === id ? { ...user, ...input } : user)
    const user = state.users.find((candidate) => candidate.id === id)!
    pushAudit({ actor: 'Minh Tran', action: 'user.update', entityType: 'User', entityId: id, correlationId: genCorrelationId(), before: null, after: input })
    return delay(user, 350)
  },
  async setUserLock(id: string, lock: boolean): Promise<AppUser> {
    if (isRealBeEnabled()) return requestRealBe<AppUser>('POST', `/api/v1/users/${id}/${lock ? 'lock' : 'unlock'}`)
    state.users = state.users.map((u) => (u.id === id ? { ...u, status: lock ? 'locked' : 'active' } : u))
    const user = state.users.find((u) => u.id === id)!
    pushAudit({ actor: 'Minh Tran', action: lock ? 'user.lock' : 'user.unlock', entityType: 'User', entityId: id, correlationId: genCorrelationId(), before: { status: lock ? 'active' : 'locked' }, after: { status: user.status } })
    return delay(user, 350)
  },
  async updateRolePermissions(roleId: string, permissions: string[]): Promise<Role> {
    if (isRealBeEnabled()) return requestRealBe<Role>('PUT', `/api/v1/roles/${roleId}/permissions`, { permissions })
    const before = state.roles.find((r) => r.id === roleId)?.permissions ?? []
    state.roles = state.roles.map((r) => (r.id === roleId ? { ...r, permissions } : r))
    const role = state.roles.find((r) => r.id === roleId)!
    pushAudit({ actor: 'Minh Tran', action: 'role.permissions.update', entityType: 'Role', entityId: roleId, correlationId: genCorrelationId(), before: { permissions: before }, after: { permissions } })
    return delay(role, 350)
  },
  async createRole(input: { name: string; code: string }): Promise<Role> {
    if (isRealBeEnabled()) return requestRealBe<Role>('POST', '/api/v1/roles', input)
    const role: Role = { id: genId('role'), code: input.code, name: input.name, description: '', permissions: [], systemDefined: false }
    state.roles = [...state.roles, role]
    pushAudit({ actor: 'Minh Tran', action: 'role.create', entityType: 'Role', entityId: role.id, correlationId: genCorrelationId(), before: null, after: input })
    return delay(role, 350)
  },
}

// ---------------------------------------------------------------------------
// Module 2 — Catalog & Tiered Pricing (port 8082, Elasticsearch routed search)
// ---------------------------------------------------------------------------
export const catalogApi = {
  async listCategories(): Promise<Category[]> {
    if (isRealBeEnabled()) return requestRealBe<Category[]>('GET', '/api/v1/categories')
    return delay([...state.categories], 250)
  },
  async listProducts(): Promise<Product[]> {
    if (isRealBeEnabled()) return requestRealBe<Product[]>('GET', '/api/v1/products')
    return delay([...state.products], 350)
  },
  /** Mirrors GET /products/search — [Elasticsearch Routed] fuzzy + faceted search. */
  async searchProducts(
    query: string,
    categoryId?: string,
    status?: string,
    onSearchEventId?: (searchEventId: string | null) => void,
  ): Promise<Product[]> {
    if (isRealBeEnabled()) {
      const params = new URLSearchParams({ q: query })
      if (categoryId && categoryId !== 'all') params.set('category', categoryId)
      if (status && status !== 'all') params.set('status', status)
      return requestRealBe<Product[]>(
        'GET',
        `/api/v1/products/search?${params.toString()}`,
        undefined,
        undefined,
        undefined,
        response => onSearchEventId?.(response.headers.get('X-Search-Event-Id')),
      )
    }
    const q = query.trim().toLowerCase()
    const results = state.products.filter((p) => {
      const matchesQuery =
        !q || p.name.toLowerCase().includes(q) || p.sku.toLowerCase().includes(q) || p.tags.some((t) => t.includes(q))
      const matchesCategory = !categoryId || categoryId === 'all' || p.categoryId === categoryId
      const matchesStatus = !status || status === 'all' || p.status === status
      return matchesQuery && matchesCategory && matchesStatus
    })
    return delay(results, 300)
  },
  async recordSearchClick(searchEventId: string, productId: string): Promise<void> {
    if (isRealBeEnabled()) {
      return requestRealBe<void>('POST', '/api/v1/search/clicks', { searchEventId, productId })
    }
  },
  async setProductStatus(id: string, status: Product['status']): Promise<Product> {
    if (isRealBeEnabled()) return requestRealBe<Product>(
      'POST',
      `/api/v1/products/${id}/${status === 'active' ? 'activate' : 'deactivate'}`,
    )
    state.products = state.products.map((p) =>
      p.id === id ? { ...p, status, indexedAt: status === 'active' ? new Date().toISOString() : p.indexedAt, updatedAt: new Date().toISOString() } : p
    )
    const product = state.products.find((p) => p.id === id)!
    pushAudit({ actor: 'Duc Nguyen', action: `product.${status === 'active' ? 'activate' : 'deactivate'}`, entityType: 'Product', entityId: id, correlationId: genCorrelationId(), before: null, after: { status } })
    return delay(product, 400)
  },
  async calculatePrice(id: string, qty: number): Promise<{ unitPrice: number; total: number; tier: string }> {
    if (isRealBeEnabled()) return requestRealBe<{ unitPrice: number; total: number; tier: string }>('GET', `/api/v1/products/${id}/calculate-price?qty=${qty}`)
    const product = state.products.find((p) => p.id === id)!
    const tier = [...product.pricingTiers].sort((a, b) => b.minQty - a.minQty).find((t) => qty >= t.minQty) ?? product.pricingTiers[0]
    return delay({ unitPrice: tier.unitPrice, total: Math.round(tier.unitPrice * qty * 100) / 100, tier: tier.label }, 250)
  },
}

// ---------------------------------------------------------------------------
// Module 3 — Inventory & TTL Reservation (port 8083)
// ---------------------------------------------------------------------------
export const inventoryApi = {
  async listInventory(): Promise<InventoryItem[]> {
    if (isRealBeEnabled()) return requestRealBe<InventoryItem[]>('GET', '/api/v1/inventory')
    return delay([...state.inventory], 300)
  },
  async listLowStock(): Promise<InventoryItem[]> {
    if (isRealBeEnabled()) return requestRealBe<InventoryItem[]>('GET', '/api/v1/inventory/low-stock')
    return delay(state.inventory.filter((i) => i.available <= i.reorderThreshold), 250)
  },
  async listReservations(): Promise<StockReservation[]> {
    if (isRealBeEnabled()) return requestRealBe<StockReservation[]>('GET', '/api/v1/inventory/reservations')
    return delay([...state.reservations], 250)
  },
  async listAdjustments(): Promise<InventoryAdjustment[]> {
    if (isRealBeEnabled()) return requestRealBe<InventoryAdjustment[]>('GET', '/api/v1/inventory/adjustments')
    return delay([...state.adjustments], 250)
  },
  async adjust(productId: string, delta: number, reason: InventoryAdjustment['reason']): Promise<InventoryItem> {
    if (isRealBeEnabled()) return requestRealBe<InventoryItem>('POST', `/api/v1/inventory/${productId}/adjust?delta=${delta}&reason=${encodeURIComponent(reason)}`)
    state.inventory = state.inventory.map((i) =>
      i.productId === productId
        ? { ...i, onHand: i.onHand + delta, available: i.available + delta, version: i.version + 1, updatedAt: new Date().toISOString() }
        : i
    )
    const item = state.inventory.find((i) => i.productId === productId)!
    const adj: InventoryAdjustment = { id: genId('adj'), productId, sku: item.sku, delta, reason, actor: 'Duc Nguyen', createdAt: new Date().toISOString() }
    state.adjustments = [adj, ...state.adjustments]
    pushAudit({ actor: 'Duc Nguyen', action: 'inventory.adjust', entityType: 'InventoryItem', entityId: productId, correlationId: genCorrelationId(), before: { onHand: item.onHand - delta }, after: { onHand: item.onHand } })
    return delay(item, 400)
  },
  async reserve(productId: string, qty: number, ttlSeconds: number): Promise<StockReservation> {
    if (isRealBeEnabled()) return requestRealBe<StockReservation>('POST', `/api/v1/inventory/reserve?productId=${productId}&qty=${qty}&ttlSeconds=${ttlSeconds}`)
    state.inventory = state.inventory.map((i) =>
      i.productId === productId ? { ...i, reserved: i.reserved + qty, available: i.available - qty, version: i.version + 1 } : i
    )
    const item = state.inventory.find((i) => i.productId === productId)!
    const rsv: StockReservation = {
      id: genId('rsv'), productId, sku: item.sku, qty, orderId: null, status: 'active',
      ttlSeconds, createdAt: new Date().toISOString(), expiresAt: new Date(Date.now() + ttlSeconds * 1000).toISOString(),
    }
    state.reservations = [rsv, ...state.reservations]
    return delay(rsv, 400)
  },
  async release(reservationId: string): Promise<StockReservation> {
    if (isRealBeEnabled()) return requestRealBe<StockReservation>('POST', `/api/v1/inventory/reservations/${reservationId}/release`)
    const rsv = state.reservations.find((r) => r.id === reservationId)!
    state.inventory = state.inventory.map((i) =>
      i.productId === rsv.productId ? { ...i, reserved: Math.max(0, i.reserved - rsv.qty), available: i.available + rsv.qty, version: i.version + 1 } : i
    )
    state.reservations = state.reservations.map((r) => (r.id === reservationId ? { ...r, status: 'released' } : r))
    return delay(state.reservations.find((r) => r.id === reservationId)!, 350)
  },
}

// ---------------------------------------------------------------------------
// Module 4 — Order Lifecycle & Workflow (port 8084)
// ---------------------------------------------------------------------------
type OrderApiResponse = {
  id: string
  tenantId: string
  customerId: string | null
  currency: string
  totalAmount: number | string
  status: Order['status']
  items: { productId: string; sku: string; name: string; quantity: number; unitPrice: number | string }[]
  createdAt: string
  updatedAt: string | null
  approvalLevel: number
  requiredApprovals: number
  requiredApprovalRoles: string[]
  approvals: NonNullable<Order['approvals']>
  history: NonNullable<Order['history']>
}

function mapOrderResponse(value: OrderApiResponse): Order {
  const shortId = value.id.slice(0, 8).toUpperCase()
  return {
    id: value.id,
    code: `ORD-${shortId}`,
    customerName: value.customerId ? `Customer ${value.customerId.slice(0, 8)}` : 'Unassigned customer',
    status: value.status,
    totalValue: Number(value.totalAmount),
    currency: value.currency,
    lineItems: (value.items ?? []).map((item) => ({
      productId: item.productId,
      sku: item.sku,
      name: item.name,
      qty: item.quantity,
      unitPrice: Number(item.unitPrice),
    })),
    saga: [],
    correlationId: '',
    requiresApproval: value.requiredApprovals > 0,
    approvalLevel: value.approvalLevel,
    requiredApprovals: value.requiredApprovals,
    requiredApprovalRoles: value.requiredApprovalRoles ?? [],
    approvals: value.approvals ?? [],
    history: value.history ?? [],
    createdAt: value.createdAt,
    updatedAt: value.updatedAt ?? value.createdAt,
  }
}

export const ordersApi = {
  async listOrders(): Promise<Order[]> {
    if (isRealBeEnabled()) {
      const result = await requestRealBe<{ content: OrderApiResponse[] }>('GET', '/api/v1/orders')
      return (result.content ?? []).map(mapOrderResponse)
    }
    return delay([...state.orders], 350)
  },
  async getOrder(id: string): Promise<Order | undefined> {
    if (isRealBeEnabled()) return mapOrderResponse(await requestRealBe<OrderApiResponse>('GET', `/api/v1/orders/${id}`))
    return delay(state.orders.find((o) => o.id === id), 300)
  },
  async submit(id: string): Promise<Order> {
    if (isRealBeEnabled()) return mapOrderResponse(await requestRealBe<OrderApiResponse>('POST', `/api/v1/orders/${id}/submit`))
    state.orders = state.orders.map((o) => (o.id === id ? { ...o, status: 'PENDING_APPROVAL', updatedAt: new Date().toISOString() } : o))
    pushAudit({ actor: 'Lan Pham', action: 'order.submit', entityType: 'Order', entityId: id, correlationId: genCorrelationId(), before: { status: 'DRAFT' }, after: { status: 'PENDING_APPROVAL' } })
    return delay(state.orders.find((o) => o.id === id)!, 450)
  },
  async approve(id: string): Promise<Order> {
    if (isRealBeEnabled()) return mapOrderResponse(await requestRealBe<OrderApiResponse>('POST', `/api/v1/orders/${id}/approve`))
    state.orders = state.orders.map((o) => (o.id === id ? { ...o, status: 'APPROVED', updatedAt: new Date().toISOString() } : o))
    pushAudit({ actor: 'Lan Pham', action: 'order.approve', entityType: 'Order', entityId: id, correlationId: genCorrelationId(), before: { status: 'PENDING_APPROVAL' }, after: { status: 'APPROVED' } })
    return delay(state.orders.find((o) => o.id === id)!, 450)
  },
  async cancel(id: string): Promise<Order> {
    if (isRealBeEnabled()) return mapOrderResponse(await requestRealBe<OrderApiResponse>('POST', `/api/v1/orders/${id}/cancel`))
    state.orders = state.orders.map((o) => (o.id === id ? { ...o, status: 'CANCELLED', updatedAt: new Date().toISOString() } : o))
    pushAudit({ actor: 'Lan Pham', action: 'order.cancel', entityType: 'Order', entityId: id, correlationId: genCorrelationId(), before: null, after: { status: 'CANCELLED' } })
    return delay(state.orders.find((o) => o.id === id)!, 450)
  },
  traceFor(order: Order): TraceContext {
    if (isRealBeEnabled()) {
      return { correlationId: order.correlationId ?? '', spans: [], source: 'UNAVAILABLE' }
    }
    if (!order.correlationId) return { correlationId: '', spans: [], source: 'MOCK' }
    const services = ['api-gateway', 'catalog-service-java', 'order-service-java', 'inventory-service-java']
    if (order.status === 'APPROVED' || order.status === 'COMPLETED') services.push('billing-service-dotnet')
    return { correlationId: order.correlationId, source: 'MOCK', spans: services.map((s) => ({ service: s, port: SERVICES[s], ok: order.status !== 'CANCELLED' || s !== 'billing-service-dotnet', durationMs: Math.round(14 + Math.random() * 80) })) }
  },
}

// ---------------------------------------------------------------------------
// Module 5 — Billing, Invoices & Idempotent Webhooks (port 8085)
// ---------------------------------------------------------------------------
type PaymentTransactionApi = {
  id: string
  invoiceId: string
  amount: number
  paymentMethod: string
  referenceNo: string
  status: string
  processedAt: string
}

function toPaymentEvent(transaction: PaymentTransactionApi): PaymentEvent {
  const status: PaymentEvent['status'] = transaction.status === 'SUCCESS'
    ? 'succeeded'
    : transaction.status === 'FAILED'
      ? 'failed'
      : 'created'

  return {
    id: transaction.id,
    invoiceId: transaction.invoiceId,
    provider: transaction.paymentMethod,
    idempotencyKey: transaction.referenceNo.replace(/^sandbox:/, ''),
    status,
    amount: Number(transaction.amount),
    createdAt: transaction.processedAt,
  }
}

export const billingApi = {
  async listInvoices(): Promise<Invoice[]> {
    if (isRealBeEnabled()) return requestRealBe<Invoice[]>('GET', '/api/v1/invoices')
    return delay([...state.invoices], 300)
  },
  async getInvoice(id: string): Promise<Invoice | undefined> {
    if (isRealBeEnabled()) return requestRealBe<Invoice>('GET', `/api/v1/invoices/${id}`)
    return delay(state.invoices.find((i) => i.id === id), 250)
  },
  async listPayments(invoiceId?: string): Promise<PaymentEvent[]> {
    if (isRealBeEnabled()) {
      const transactions = await requestRealBe<PaymentTransactionApi[]>('GET', '/api/v1/payments')
      return transactions
        .filter((transaction) => !invoiceId || transaction.invoiceId === invoiceId)
        .map(toPaymentEvent)
    }
    const rows = invoiceId ? state.payments.filter((p) => p.invoiceId === invoiceId) : [...state.payments]
    return delay(rows, 250)
  },
  async mockCreatePayment(invoiceId: string, amount: number, idempotencyKey: string): Promise<PaymentEvent> {
    if (isRealBeEnabled()) {
      const transaction = await requestRealBe<PaymentTransactionApi>(
        'POST',
        '/api/v1/payments/mock-create',
        { invoiceId, idempotencyKey },
      )
      return toPaymentEvent(transaction)
    }
    const evt: PaymentEvent = { id: genId('pay'), invoiceId, provider: 'mock-gateway', idempotencyKey, status: 'created', amount, createdAt: new Date().toISOString() }
    state.payments = [evt, ...state.payments]
    return delay(evt, 400)
  },
  /** Simulates the idempotent webhook: replays with the same key are ignored, not double-applied. */
  async mockWebhookSuccess(idempotencyKey: string): Promise<PaymentEvent> {
    if (isRealBeEnabled()) {
      return requestRealBe<PaymentEvent>('POST', '/api/v1/payments/webhook/mock-success', { idempotencyKey })
    }
    const existingSucceeded = state.payments.find((p) => p.idempotencyKey === idempotencyKey && p.status === 'succeeded')
    if (existingSucceeded) {
      const dup: PaymentEvent = { ...existingSucceeded, id: genId('pay'), status: 'duplicate_ignored', createdAt: new Date().toISOString() }
      state.payments = [dup, ...state.payments]
      return delay(dup, 300)
    }
    state.payments = state.payments.map((p) => (p.idempotencyKey === idempotencyKey ? { ...p, status: 'succeeded' } : p))
    const evt = state.payments.find((p) => p.idempotencyKey === idempotencyKey)!
    state.invoices = state.invoices.map((inv) => (inv.id === evt.invoiceId ? { ...inv, status: 'paid', paidAt: new Date().toISOString() } : inv))
    pushAudit({ actor: 'System', action: 'payment.webhook.received', entityType: 'PaymentEvent', entityId: evt.id, correlationId: genCorrelationId(), before: null, after: { status: 'succeeded' } })
    return delay(evt, 400)
  },
}

// ---------------------------------------------------------------------------
// Module 6 — Audit Logs (port 8086)
// ---------------------------------------------------------------------------
export const auditApi = {
  async listAuditLogs(): Promise<AuditLog[]> {
    if (isRealBeEnabled()) return requestRealBe<AuditLog[]>('GET', '/api/v1/audits')
    return delay([...state.auditLogs], 300)
  },
  async getAuditLog(id: string): Promise<AuditLog | undefined> {
    if (isRealBeEnabled()) return requestRealBe<AuditLog>('GET', `/api/v1/audits/${id}`)
    return delay(state.auditLogs.find((a) => a.id === id), 200)
  },
}

// ---------------------------------------------------------------------------
// Module 7 — Notifications, Reports & Jobs (ports 8091-8093)
// ---------------------------------------------------------------------------
type NotificationApiResponse = {
  id: string
  eventType: string
  message: string
  isRead: boolean
  createdAt: string
}

function toAppNotification(notification: NotificationApiResponse): AppNotification {
  const title = notification.eventType
    .split(/[._]/)
    .filter(Boolean)
    .map((part) => part[0].toUpperCase() + part.slice(1))
    .join(' ')
  const severity: AppNotification['severity'] = notification.eventType.includes('failed')
    ? 'critical'
    : notification.eventType.includes('low_stock') || notification.eventType.includes('cancelled')
      ? 'warning'
      : 'info'

  return {
    id: notification.id,
    title: title || 'Notification',
    message: notification.message,
    severity,
    read: notification.isRead,
    createdAt: notification.createdAt,
  }
}

export const opsApi = {
  async listNotifications(): Promise<AppNotification[]> {
    if (isRealBeEnabled()) {
      const notifications = await requestRealBe<NotificationApiResponse[]>('GET', '/api/v1/notifications')
      return notifications.map(toAppNotification)
    }
    return delay([...state.notifications], 250)
  },
  async unreadCount(): Promise<number> {
    if (isRealBeEnabled()) {
      const result = await requestRealBe<{ unreadCount: number }>('GET', '/api/v1/notifications/unread-count')
      return result.unreadCount
    }
    return delay(state.notifications.filter(notification => !notification.read).length, 200)
  },
  async markRead(id: string): Promise<void> {
    if (isRealBeEnabled()) {
      await requestRealBe<void>('POST', `/api/v1/notifications/${id}/read`)
      return
    }
    state.notifications = state.notifications.map((n) => (n.id === id ? { ...n, read: true } : n))
    await delay(undefined, 200)
  },
  async markAllRead(): Promise<void> {
    if (isRealBeEnabled()) {
      await requestRealBe<void>('POST', '/api/v1/notifications/read-all')
      return
    }
    state.notifications = state.notifications.map((notification) => ({ ...notification, read: true }))
    await delay(undefined, 200)
  },
  async dashboard(): Promise<DashboardMetrics> {
    if (isRealBeEnabled()) return requestRealBe<DashboardMetrics>('GET', '/api/v1/reports/dashboard')
    const ordersByStatusMap = new Map<string, number>()
    state.orders.forEach((o) => ordersByStatusMap.set(o.status, (ordersByStatusMap.get(o.status) ?? 0) + 1))
    const metrics: DashboardMetrics = {
      revenueToday: [{ currency: 'USD', amount: seed.revenueTrend[seed.revenueTrend.length - 1].revenue }],
      revenueTrend: seed.revenueTrend.map((point) => ({ ...point, currency: 'USD' })),
      ordersByStatus: Array.from(ordersByStatusMap.entries()).map(([status, count]) => ({ status: status as Order['status'], count })),
      lowStockCount: state.inventory.filter((i) => i.available <= i.reorderThreshold).length,
      pendingApprovals: state.orders.filter((o) => o.status === 'PENDING_APPROVAL').length,
      activeReservations: state.reservations.filter((r) => r.status === 'active').length,
      p95LatencyMs: null,
      tracesLast24h: null,
      from: new Date(Date.now() - 13 * 86400000).toISOString().slice(0, 10),
      to: new Date().toISOString().slice(0, 10),
      dataAsOf: null,
      unavailableMetrics: ['lowStockCount', 'activeReservations', 'p95LatencyMs', 'tracesLast24h'],
    }
    return delay(metrics, 400)
  },
  async triggerReconciliation(): Promise<{ jobId: string; status: string; correlationId: string; orderInvoiceCheck: string; bankFeedStatus: string; matchedInvoices: number; missingInvoices: number; amountMismatches: number; findings: string[] }> {
    if (isRealBeEnabled()) return requestRealBe('POST', '/api/v1/jobs/trigger-reconciliation')
    const result = { jobId: genId('job'), status: 'partial', correlationId: genCorrelationId(), orderInvoiceCheck: 'completed', bankFeedStatus: 'not_configured', matchedInvoices: 0, missingInvoices: 0, amountMismatches: 0, findings: ['BANK_FEED_NOT_CONFIGURED'] }
    pushAudit({ actor: 'Minh Tran', action: 'jobs.trigger_reconciliation', entityType: 'Job', entityId: result.jobId, correlationId: result.correlationId, before: null, after: { status: 'queued' } })
    return delay(result, 500)
  },
  async exportRevenueExcel(exportPassword: string): Promise<{ fileName: string; correlationId: string; blob: Blob | null }> {
    if (isRealBeEnabled()) {
      const fallbackName = `bizledger-revenue-${new Date().toISOString().slice(0, 10)}.xlsx`
      return downloadRealBe('/api/v1/reports/revenue/export-excel', fallbackName, exportPassword)
    }
    return delay({ fileName: `bizledger-revenue-${new Date().toISOString().slice(0, 10)}.xlsx`, correlationId: genCorrelationId(), blob: null }, 600)
  },
}

export const traceApi = { withTrace }

// ---------------------------------------------------------------------------
// Extended APIs — Module 8-13 (BizLedger-Extended-APIs.md)
// ---------------------------------------------------------------------------

// --- Types ---
export type WebhookSubscription = {
  id: string; tenantId: string; url: string; eventTypes: string[]
  secret?: string; status: 'active' | 'failing' | 'paused'
  successRate: number; lastDeliveryAt: string | null; createdAt: string
}
export type WebhookDelivery = {
  id: string; subscriptionId: string; eventId: string; eventType: string
  status: string; httpStatus: number | null; failureReason: string | null
  attemptCount: number; nextAttemptAt: string | null; isTest: boolean
  createdAt: string; updatedAt: string
}
export type ApiKey = {
  id: string; name: string; prefix: string; scopes: string[]
  status: 'active' | 'expired' | 'revoked'; lastUsedAt: string | null; createdAt: string; expiresAt: string | null
}
export type SsoProvider = {
  id: string; name: 'Okta' | 'Azure AD' | 'Google Workspace'
  protocol: 'OIDC' | 'SAML'; status: 'configured' | 'not_configured'
}
export type FeatureFlag = {
  key: string; description: string; rolloutPct: number
  status: 'active' | 'inactive' | 'kill_switched'; tenantOverrides: string[]
}
export type ServiceHealth = { name: string; status: 'up' | 'down' | 'degraded'; latencyMs: number }
export type SearchAnalyticRow = {
  query: string; hits: number; results: number; zeroResultHits?: number; ctr: number | null
}
export type SearchReindexResult = {
  jobId: string; type: 'full' | 'incremental'; status: 'queued' | 'running' | 'failed' | 'completed'
  stage: 'indexing' | 'completed'; progressPercent: number
  processedCount: number; expectedCount: number; indexedCount: number
  attemptCount: number; lastError: string | null; createdAt: string; updatedAt: string; completedAt: string | null
}
export type FxRate = { currency: string; code: string; rate: number; change24h: number | null }
export type FxRateSnapshot = {
  baseCurrency: string; rates: FxRate[]; updatedAt: string | null; source: string; mode: 'LIVE' | 'MOCK'
}
export type Subscription = {
  id: string; plan: string; customer: string; status: 'active' | 'cancelled' | 'past_due' | 'cancel_at_period_end'
  amount: number; currency: string; nextBillingAt: string | null; createdAt: string
  billingCycle?: 'MONTHLY' | 'YEARLY'
}
export type CdcSubscription = {
  id: string; endpoint: string; tables: string[]
  lastSyncAt: string | null; status: 'active' | 'error'
}
export type ComplianceDataExportResponse = {
  status: string
  includedServices: string[]
  missingServices: string[]
  downloadUrl: string
  exportedData: Record<string, unknown>
}
export type ComplianceErasureRequest = {
  requestId: string
  tenantId: string
  subjectId: string
  status: string
  processedServices: string[]
  pendingServices: string[]
  anonymizedFields: string[]
  retainedFields: string[]
  revokedApiKeys: number
  reason: string
  requestedAt: string
  identityProcessedAt: string
}

// --- Seed data ---
const extState = {
  webhooks: [
    { id: 'wh-1', tenantId: 'tn_bizledger', url: 'https://myapp.io/hooks/orders', eventTypes: ['order.status_changed', 'order.approved'], secret: 'whsec_abc123xyz', status: 'active' as const, successRate: 98.4, lastDeliveryAt: new Date(Date.now() - 120000).toISOString(), createdAt: new Date(Date.now() - 86400000 * 5).toISOString() },
    { id: 'wh-2', tenantId: 'tn_bizledger', url: 'https://erp.corp.net/receive', eventTypes: ['inventory.low_stock'], secret: 'whsec_def456uvw', status: 'failing' as const, successRate: 22.1, lastDeliveryAt: new Date(Date.now() - 3600000).toISOString(), createdAt: new Date(Date.now() - 86400000 * 12).toISOString() },
    { id: 'wh-3', tenantId: 'tn_bizledger', url: 'https://slack-proxy.io/biz', eventTypes: ['payment.succeeded', 'order.cancelled'], secret: 'whsec_ghi789rst', status: 'active' as const, successRate: 100, lastDeliveryAt: new Date(Date.now() - 60000).toISOString(), createdAt: new Date(Date.now() - 86400000 * 2).toISOString() },
  ] as WebhookSubscription[],
  apiKeys: [
    { id: 'key-1', name: 'ERP Integration', prefix: 'blk_live_aBc1', scopes: ['order:read', 'inventory:read'], status: 'active' as const, lastUsedAt: new Date(Date.now() - 30000).toISOString(), createdAt: new Date(Date.now() - 86400000 * 30).toISOString(), expiresAt: new Date(Date.now() + 86400000 * 60).toISOString() },
    { id: 'key-2', name: 'BI Dashboard', prefix: 'blk_live_xYz9', scopes: ['reports:read'], status: 'active' as const, lastUsedAt: new Date(Date.now() - 86400000).toISOString(), createdAt: new Date(Date.now() - 86400000 * 60).toISOString(), expiresAt: new Date(Date.now() + 86400000 * 30).toISOString() },
    { id: 'key-3', name: 'Legacy Key', prefix: 'blk_live_qRs4', scopes: ['product:read'], status: 'revoked' as const, lastUsedAt: null, createdAt: new Date(Date.now() - 86400000 * 90).toISOString(), expiresAt: new Date(Date.now() - 86400000).toISOString() },
  ] as ApiKey[],
  featureFlags: [
    { key: 'new-checkout-flow', description: 'Redesigned multi-step checkout with address autocomplete', rolloutPct: 35, status: 'active' as const, tenantOverrides: ['tn_demo', 'tn_pilot'] },
    { key: 'es-recommendations', description: 'ML-powered Elasticsearch product recommendations', rolloutPct: 10, status: 'active' as const, tenantOverrides: [] },
    { key: 'bulk-order-import', description: 'CSV bulk order import with validation pipeline', rolloutPct: 100, status: 'active' as const, tenantOverrides: [] },
    { key: 'legacy-pricing-engine', description: 'Old tiered pricing engine (being phased out)', rolloutPct: 0, status: 'kill_switched' as const, tenantOverrides: [] },
    { key: 'otel-traces', description: 'OpenTelemetry trace export to Grafana Tempo', rolloutPct: 50, status: 'inactive' as const, tenantOverrides: ['tn_bizledger'] },
  ] as FeatureFlag[],
  subscriptions: [
    { id: 'sub-1', plan: 'Enterprise Pro', customer: 'BizLedger Demo Corp', status: 'active' as const, amount: 1200, currency: 'USD', nextBillingAt: new Date(Date.now() + 86400000 * 22).toISOString(), createdAt: new Date(Date.now() - 86400000 * 90).toISOString() },
    { id: 'sub-2', plan: 'Starter', customer: 'Alpha Retail Ltd.', status: 'past_due' as const, amount: 199, currency: 'USD', nextBillingAt: new Date(Date.now() - 86400000 * 3).toISOString(), createdAt: new Date(Date.now() - 86400000 * 180).toISOString() },
    { id: 'sub-3', plan: 'Growth', customer: 'Nguyen & Co.', status: 'cancelled' as const, amount: 499, currency: 'USD', nextBillingAt: null, createdAt: new Date(Date.now() - 86400000 * 365).toISOString() },
  ] as Subscription[],
  cdcSubscriptions: [
    { id: 'cdc-1', endpoint: 'https://warehouse.corp/debezium', tables: ['orders', 'order_items'], lastSyncAt: new Date(Date.now() - 45000).toISOString(), status: 'active' as const },
    { id: 'cdc-2', endpoint: 'https://bi.myapp.io/stream', tables: ['products', 'inventory'], lastSyncAt: new Date(Date.now() - 120000).toISOString(), status: 'active' as const },
  ] as CdcSubscription[],
  erasureRequests: [] as ComplianceErasureRequest[],
}

const SSO_PROVIDERS: SsoProvider[] = [
  { id: 'sso-okta', name: 'Okta', protocol: 'OIDC', status: 'configured' },
  { id: 'sso-azure', name: 'Azure AD', protocol: 'SAML', status: 'not_configured' },
  { id: 'sso-google', name: 'Google Workspace', protocol: 'OIDC', status: 'not_configured' },
]

const FX_RATES: FxRate[] = [
  { currency: 'Euro', code: 'EUR', rate: 0.9215, change24h: -0.12 },
  { currency: 'British Pound', code: 'GBP', rate: 0.7891, change24h: 0.08 },
  { currency: 'Vietnamese Dong', code: 'VND', rate: 25430, change24h: 15 },
  { currency: 'Japanese Yen', code: 'JPY', rate: 149.72, change24h: -0.45 },
  { currency: 'Singapore Dollar', code: 'SGD', rate: 1.3412, change24h: 0.02 },
  { currency: 'Thai Baht', code: 'THB', rate: 35.14, change24h: 0.31 },
]

const SEARCH_ANALYTICS: SearchAnalyticRow[] = [
  { query: 'wireless headphones', hits: 1420, results: 34, ctr: 68.4 },
  { query: 'office chair ergonomic', hits: 891, results: 12, ctr: 54.2 },
  { query: 'macbook pro', hits: 743, results: 8, ctr: 72.1 },
  { query: 'standing desk', hits: 612, results: 21, ctr: 47.8 },
  { query: 'mechanical keyboard', hits: 589, results: 28, ctr: 61.3 },
  { query: '4k monitor', hits: 502, results: 15, ctr: 59.7 },
  { query: 'usb-c hub', hits: 398, results: 41, ctr: 38.2 },
  { query: 'noise cancelling', hits: 312, results: 0, ctr: 0 },
  { query: 'gaming mouse', hits: 287, results: 19, ctr: 43.6 },
  { query: 'webcam hd', hits: 241, results: 22, ctr: 55.1 },
]

const SERVICE_HEALTH: ServiceHealth[] = [
  { name: 'PostgreSQL', status: 'up', latencyMs: 4 },
  { name: 'Kafka', status: 'up', latencyMs: 12 },
  { name: 'Elasticsearch', status: 'up', latencyMs: 23 },
  { name: 'Redis', status: 'degraded', latencyMs: 87 },
]

// ---------- extendedApi ----------
async function waitForReindexJob(
  initial: SearchReindexResult,
  onProgress?: (job: SearchReindexResult) => void,
): Promise<SearchReindexResult> {
  let current = initial
  onProgress?.(current)
  while (current.status === 'queued' || current.status === 'running') {
    await new Promise(resolve => setTimeout(resolve, 1000))
    current = await requestRealBe<SearchReindexResult>(
      'GET', `/api/v1/search/reindex/jobs/${encodeURIComponent(current.jobId)}`,
    )
    onProgress?.(current)
  }
  return current
}

export const extendedApi = {
  // Module 8 — Real-Time & Webhooks
  async listWebhooks(): Promise<WebhookSubscription[]> {
    if (isRealBeEnabled()) return requestRealBe<WebhookSubscription[]>('GET', '/api/v1/notifications/webhooks')
    return delay([...extState.webhooks], 300)
  },
  async createWebhook(input: { url: string; eventTypes: string[] }): Promise<WebhookSubscription> {
    if (isRealBeEnabled()) return requestRealBe<WebhookSubscription>('POST', '/api/v1/notifications/webhooks', input)
    const wh: WebhookSubscription = { id: genId('wh'), tenantId: 'tn_bizledger', url: input.url, eventTypes: input.eventTypes, secret: `whsec_${genId('').slice(0, 16)}`, status: 'active', successRate: 100, lastDeliveryAt: null, createdAt: new Date().toISOString() }
    extState.webhooks = [wh, ...extState.webhooks]; return delay(wh, 400)
  },
  async deleteWebhook(id: string): Promise<void> {
    if (isRealBeEnabled()) return requestRealBe<void>('DELETE', `/api/v1/notifications/webhooks/${id}`)
    extState.webhooks = extState.webhooks.filter(w => w.id !== id); return delay(undefined as unknown as void, 300)
  },
  async testWebhook(id: string): Promise<{ delivered: boolean; statusCode: number; durationMs: number }> {
    if (isRealBeEnabled()) return requestRealBe<{ delivered: boolean; statusCode: number; durationMs: number }>('POST', `/api/v1/notifications/webhooks/${id}/test`)
    void id; return delay({ delivered: true, statusCode: 200, durationMs: Math.round(80 + Math.random() * 120) }, 600)
  },
  async listWebhookDeliveries(id: string, page = 0, pageSize = 25): Promise<WebhookDelivery[]> {
    if (isRealBeEnabled()) return requestRealBe<WebhookDelivery[]>('GET', `/api/v1/notifications/webhooks/${encodeURIComponent(id)}/deliveries?page=${page}&pageSize=${pageSize}`)
    void id; void page; void pageSize; return delay([], 200)
  },
  async realtimeSnapshot(): Promise<{ type: string; payload: string; ts: string }[]> {
    if (isRealBeEnabled()) return requestRealBe<{ type: string; payload: string; ts: string }[]>('GET', '/api/v1/notifications/realtime')
    return delay([
      { type: 'order.status_changed', payload: `ORD-${Math.floor(Math.random() * 9000 + 1000)} → APPROVED`, ts: new Date().toISOString() },
      { type: 'inventory.ttl_expiring', payload: `SKU-MX400 reservation expires in 2m`, ts: new Date(Date.now() - 5000).toISOString() },
      { type: 'payment.succeeded', payload: `Invoice INV-2891 paid $1,240.00`, ts: new Date(Date.now() - 12000).toISOString() },
    ], 200)
  },

  // Module 9 — Identity Federation & API Keys
  async listSsoProviders(): Promise<SsoProvider[]> {
    if (isRealBeEnabled()) return requestRealBe<SsoProvider[]>('GET', '/api/v1/auth/sso/providers')
    return delay([...SSO_PROVIDERS], 250)
  },
  async enrollMfa(): Promise<{ secret: string; qrUri: string }> {
    if (isRealBeEnabled()) return requestRealBe<{ secret: string; qrUri: string }>('POST', '/api/v1/mfa/enroll')
    return delay({ secret: 'JBSWY3DPEHPK3PXP', qrUri: 'otpauth://totp/BizLedger:minh@corp.io?secret=JBSWY3DPEHPK3PXP&issuer=BizLedger' }, 500)
  },
  async getMfaStatus(): Promise<{ enabled: boolean }> {
    if (isRealBeEnabled()) return requestRealBe<{ enabled: boolean }>('GET', '/api/v1/mfa/status')
    return delay({ enabled: false }, 250)
  },
  async verifyMfa(code: string): Promise<{ verified: boolean; enabled?: boolean; reauthenticate?: boolean }> {
    if (isRealBeEnabled()) return requestRealBe<{ verified: boolean; enabled?: boolean; reauthenticate?: boolean }>('POST', '/api/v1/mfa/verify', { code })
    return delay({ verified: code.length === 6 }, 400)
  },
  async disableMfa(code: string): Promise<{ enabled: boolean; reauthenticate: boolean }> {
    if (isRealBeEnabled()) return requestRealBe<{ enabled: boolean; reauthenticate: boolean }>('POST', '/api/v1/mfa/disable', { code })
    return delay({ enabled: false, reauthenticate: true }, 350)
  },
  async listApiKeys(): Promise<ApiKey[]> {
    if (isRealBeEnabled()) return requestRealBe<ApiKey[]>('GET', '/api/v1/api-keys')
    return delay([...extState.apiKeys], 250)
  },
  async createApiKey(input: { name: string; scopes: string[]; expiresAt?: string }): Promise<ApiKey & { fullKey: string }> {
    if (isRealBeEnabled()) return requestRealBe<ApiKey & { fullKey: string }>('POST', '/api/v1/api-keys', input)
    const fullKey = `blk_live_${genId('').replace(/-/g, '').slice(0, 32)}`
    const createdAt = new Date().toISOString()
    const key: ApiKey = { id: genId('key'), name: input.name, prefix: fullKey.slice(0, 16), scopes: input.scopes, status: 'active', lastUsedAt: null, createdAt, expiresAt: input.expiresAt || new Date(Date.now() + 90 * 86400000).toISOString() }
    extState.apiKeys = [key, ...extState.apiKeys]; return delay({ ...key, fullKey }, 500)
  },
  async revokeApiKey(id: string): Promise<void> {
    if (isRealBeEnabled()) return requestRealBe<void>('DELETE', `/api/v1/api-keys/${id}`)
    extState.apiKeys = extState.apiKeys.map(k => k.id === id ? { ...k, status: 'revoked' as const } : k); return delay(undefined as unknown as void, 300)
  },

  // Module 10 — Search Intelligence
  async autocomplete(q: string): Promise<string[]> {
    if (isRealBeEnabled()) return requestRealBe<string[]>('GET', `/api/v1/products/autocomplete?q=${encodeURIComponent(q)}`)
    const pool = ['wireless headphones', 'wireless keyboard', 'wireless mouse', 'office chair', 'office desk', 'office lamp', 'mechanical keyboard', 'mechanical switch', 'monitor 4k', 'monitor arm', 'usb-c hub', 'usb dock', 'webcam hd', 'standing desk', 'laptop stand']
    return delay(pool.filter(s => s.startsWith(q.toLowerCase())).slice(0, 6), 150)
  },
  async recommendations(productId: string): Promise<{ id: string; name: string; sku: string; price: number }[]> {
    if (isRealBeEnabled()) return requestRealBe<{ id: string; name: string; sku: string; price: number }[]>('GET', `/api/v1/products/${productId}/recommendations`)
    void productId
    return delay([
      { id: genId('p'), name: 'Ergonomic Wrist Rest', sku: 'ACC-WR01', price: 29.99 },
      { id: genId('p'), name: 'Premium USB-C Hub 7-in-1', sku: 'ACC-HUB7', price: 79.99 },
      { id: genId('p'), name: 'Monitor Calibration Kit', sku: 'ACC-CAL1', price: 49.99 },
      { id: genId('p'), name: 'Cable Management Kit', sku: 'ACC-CBL2', price: 19.99 },
    ], 300)
  },
  async searchAnalytics(): Promise<SearchAnalyticRow[]> {
    if (isRealBeEnabled()) return requestRealBe<SearchAnalyticRow[]>('GET', '/api/v1/search/analytics')
    return delay([...SEARCH_ANALYTICS], 300)
  },
  async triggerReindex(
    type: 'full' | 'incremental',
    onProgress?: (job: SearchReindexResult) => void,
  ): Promise<SearchReindexResult> {
    if (isRealBeEnabled()) {
      const queued = await requestRealBe<SearchReindexResult>('POST', `/api/v1/search/reindex?type=${type}`)
      return waitForReindexJob(queued, onProgress)
    }
    const now = new Date().toISOString()
    const complete: SearchReindexResult = {
      jobId: genId('reindex'), type, status: 'completed', stage: 'completed', progressPercent: 100,
      processedCount: 0, expectedCount: 0, indexedCount: 0, attemptCount: 0, lastError: null,
      createdAt: now, updatedAt: now, completedAt: now,
    }
    onProgress?.(complete)
    return delay(complete, 300)
  },
  async resumeReindex(
    jobId: string,
    onProgress?: (job: SearchReindexResult) => void,
  ): Promise<SearchReindexResult> {
    const queued = await requestRealBe<SearchReindexResult>(
      'POST', `/api/v1/search/reindex/jobs/${encodeURIComponent(jobId)}/resume`,
    )
    return waitForReindexJob(queued, onProgress)
  },

  // Module 11 — Platform Health & Feature Flags
  async healthLiveness(): Promise<{ alive: boolean }> {
    if (isRealBeEnabled()) return requestRealBe<{ alive: boolean }>('GET', '/api/v1/health/liveness')
    return delay({ alive: true }, 100)
  },
  async healthReadiness(): Promise<{ ready: boolean; services: ServiceHealth[] }> {
    if (isRealBeEnabled()) return requestRealBe<{ ready: boolean; services: ServiceHealth[] }>('GET', '/api/v1/health/readiness')
    return delay({ ready: true, services: [...SERVICE_HEALTH] }, 250)
  },
  async listFeatureFlags(): Promise<FeatureFlag[]> {
    if (isRealBeEnabled()) return requestRealBe<FeatureFlag[]>('GET', '/api/v1/feature-flags')
    return delay([...extState.featureFlags], 250)
  },
  async updateFeatureFlag(key: string, patch: Partial<FeatureFlag>): Promise<FeatureFlag> {
    if (isRealBeEnabled()) return requestRealBe<FeatureFlag>('PUT', `/api/v1/feature-flags/${key}`, patch)
    extState.featureFlags = extState.featureFlags.map(f => f.key === key ? { ...f, ...patch } : f)
    return delay(extState.featureFlags.find(f => f.key === key)!, 400)
  },
  async getRateLimit(): Promise<{ tenantId: string; limit: number; remaining: number | null; resetAt: string | null; refillPerSecond: number; enforcement: string }> {
    if (isRealBeEnabled()) {
      const tenantId = localStorage.getItem('tenant_id')
      if (!tenantId) throw new Error('A signed-in tenant is required to read rate limits')
      return requestRealBe<{ tenantId: string; limit: number; remaining: number | null; resetAt: string | null; refillPerSecond: number; enforcement: string }>(
        'GET', `/api/v1/rate-limits/${encodeURIComponent(tenantId)}`, undefined, tenantId,
      )
    }
    return delay({ tenantId: 'mock-tenant', limit: 10000, remaining: null, resetAt: null, refillPerSecond: 2.77, enforcement: 'mock' }, 200)
  },

  // Module 12 — Compliance & Governance
  async requestDataExport(subjectId: string): Promise<ComplianceDataExportResponse> {
    if (isRealBeEnabled()) return requestRealBe<ComplianceDataExportResponse>('POST', `/api/v1/compliance/data-export?subjectId=${encodeURIComponent(subjectId)}`)
    const exportedData = { subjectId, mode: 'MOCK', exportedAt: new Date().toISOString() }
    const downloadUrl = `data:application/json;charset=utf-8,${encodeURIComponent(JSON.stringify(exportedData, null, 2))}`
    return delay({
      status: 'MOCK_PARTIAL', includedServices: ['identity'],
      missingServices: ['catalog', 'inventory', 'orders', 'payments', 'reporting', 'audit', 'notifications'],
      downloadUrl, exportedData,
    }, 400)
  },
  async requestErasure(subjectId: string): Promise<ComplianceErasureRequest> {
    if (isRealBeEnabled()) return requestRealBe<ComplianceErasureRequest>('POST', `/api/v1/compliance/data-erasure?subjectId=${encodeURIComponent(subjectId)}`)
    const result: ComplianceErasureRequest = {
      requestId: genId('erase'), tenantId: 'mock-tenant', subjectId, status: 'MOCK_PARTIAL',
      processedServices: ['identity'],
      pendingServices: ['catalog', 'inventory', 'orders', 'payments', 'reporting', 'audit', 'notifications'],
      anonymizedFields: ['fullName', 'email', 'passwordHash', 'mfaSecret', 'mfaEnabled', 'mfaLastUsedCounter', 'ssoSubject', 'ssoProvider', 'active'],
      retainedFields: ['id', 'tenantId', 'createdAt'], revokedApiKeys: 0,
      reason: 'Mock request only. Downstream service processing and retention policy are not verified.',
      requestedAt: new Date().toISOString(), identityProcessedAt: new Date().toISOString(),
    }
    extState.erasureRequests = [result, ...extState.erasureRequests]
    return delay(result, 400)
  },
  async getErasureRequest(requestId: string): Promise<ComplianceErasureRequest> {
    if (isRealBeEnabled()) return requestRealBe<ComplianceErasureRequest>('GET', `/api/v1/compliance/data-erasure/${encodeURIComponent(requestId)}`)
    const result = extState.erasureRequests.find(request => request.requestId === requestId)
    if (!result) throw new Error('Data erasure request was not found in mock mode')
    return delay(result, 200)
  },
  async listErasureRequests(): Promise<ComplianceErasureRequest[]> {
    if (isRealBeEnabled()) return requestRealBe<ComplianceErasureRequest[]>('GET', '/api/v1/compliance/data-erasure')
    return delay([...extState.erasureRequests], 200)
  },
  async exportAuditSiem(): Promise<void> {
    if (isRealBeEnabled()) return downloadAuditNdjson()
    const sample = `${JSON.stringify({ eventId: 'mock-audit-event', eventType: 'mock.export', tenantId: 'tn_bizledger', timestamp: new Date().toISOString() })}\n`
    saveBrowserDownload(new Blob([sample], { type: 'application/x-ndjson' }), 'audit-logs.ndjson')
    return delay(undefined, 300)
  },
  async listCdcSubscriptions(): Promise<CdcSubscription[]> {
    if (isRealBeEnabled()) return requestRealBe<CdcSubscription[]>('GET', '/api/v1/compliance/cdc')
    return delay([...extState.cdcSubscriptions], 250)
  },
  async createCdcSubscription(input: { endpoint: string; tables: string[] }): Promise<CdcSubscription> {
    if (isRealBeEnabled()) return requestRealBe<CdcSubscription>('POST', '/api/v1/compliance/cdc', input)
    const cdc: CdcSubscription = { id: genId('cdc'), endpoint: input.endpoint, tables: input.tables, lastSyncAt: null, status: 'active' }
    extState.cdcSubscriptions = [...extState.cdcSubscriptions, cdc]; return delay(cdc, 400)
  },

  // Module 13 — Extended Payments & Subscriptions
  async listFxRates(): Promise<FxRateSnapshot> {
    if (isRealBeEnabled()) return requestRealBe<FxRateSnapshot>('GET', '/api/v1/payments/fx-rates')
    return delay({
      baseCurrency: 'USD', rates: [...FX_RATES], updatedAt: null,
      source: 'Sample data', mode: 'MOCK',
    }, 200)
  },
  async refundPayment(paymentId: string, amount: number): Promise<{ refundId: string; paymentId: string; status: string; refundedAmount: number }> {
    if (isRealBeEnabled()) return requestRealBe<{
      refundId: string; paymentId: string; status: string; refundedAmount: number
    }>('POST', `/api/v1/payments/${paymentId}/refund?amount=${amount}`)
    return delay({
      refundId: genId('ref'), paymentId, status: 'SUCCESS', refundedAmount: amount,
    }, 500)
  },
  async listSubscriptions(): Promise<Subscription[]> {
    if (isRealBeEnabled()) return requestRealBe<Subscription[]>('GET', '/api/v1/subscriptions')
    return delay([...extState.subscriptions], 300)
  },
  async createSubscription(input: { plan: string; customer: string; amount: number; currency: string }): Promise<Subscription> {
    if (isRealBeEnabled()) return requestRealBe<Subscription>('POST', '/api/v1/subscriptions', input)
    const sub: Subscription = { id: genId('sub'), ...input, status: 'active', nextBillingAt: new Date(Date.now() + 86400000 * 30).toISOString(), createdAt: new Date().toISOString() }
    extState.subscriptions = [sub, ...extState.subscriptions]; return delay(sub, 450)
  },
  async cancelSubscription(id: string, immediately: boolean): Promise<Subscription> {
    if (isRealBeEnabled()) return requestRealBe<Subscription>('POST', `/api/v1/subscriptions/${id}/cancel?immediately=${immediately}`)
    extState.subscriptions = extState.subscriptions.map(s => s.id === id ? { ...s, status: 'cancelled' as const, nextBillingAt: immediately ? null : s.nextBillingAt } : s)
    return delay(extState.subscriptions.find(s => s.id === id)!, 400)
  },
}
