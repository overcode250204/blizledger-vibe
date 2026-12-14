// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { extendedApi, identityApi, isRealBeEnabled, setAccessToken, setRealBeEnabled } from './mockApi'

describe('identity API client', () => {
  afterEach(() => {
    localStorage.clear()
    setAccessToken(null)
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('posts login credentials through the identity-service route and unwraps the API envelope', async () => {
    const auth = {
      accessToken: 'access-token',
      tokenType: 'Bearer',
      userId: 'user-1',
      tenantId: 'tenant-1',
      email: 'owner@example.com',
      fullName: 'Tenant Owner',
      roles: ['OWNER'],
      permissions: ['*'],
    }
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ data: auth }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await expect(identityApi.login('owner@example.com', 'correct-horse')).resolves.toEqual(auth)

    expect(fetchMock).toHaveBeenCalledOnce()
    const [url, options] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('http://localhost:8080/identity-service/api/v1/auth/login')
    expect(options.method).toBe('POST')
    expect(options.credentials).toBe('include')
    expect(JSON.parse(String(options.body))).toEqual({ email: 'owner@example.com', password: 'correct-horse' })
  })

  it('uses the live backend by default and honors the mock-mode switch', () => {
    expect(isRealBeEnabled()).toBe(true)
    setRealBeEnabled(false)
    expect(isRealBeEnabled()).toBe(false)
    setRealBeEnabled(true)
    expect(isRealBeEnabled()).toBe(true)
  })

  it('uses the in-memory login response when mock mode is selected', async () => {
    localStorage.setItem('USE_REAL_BE', 'false')
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    await expect(identityApi.login('demo@example.com', 'demo-password')).resolves.toMatchObject({
      accessToken: 'mock_jwt_token',
      tokenType: 'Bearer',
    })
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('uses the configured gateway URL and removes a trailing slash', async () => {
    vi.stubEnv('VITE_GATEWAY_URL', 'https://gateway.bizledger.test/')
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ data: { accessToken: 'configured-token' } }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await identityApi.login('owner@example.com', 'correct-horse')

    const [url] = fetchMock.mock.calls[0] as [string]
    expect(url).toBe('https://gateway.bizledger.test/identity-service/api/v1/auth/login')
  })

  it('refreshes an expired session once and retries the protected request', async () => {
    setAccessToken('expired-token')
    localStorage.setItem('tenant_id', 'tenant-1')
    const auth = {
      accessToken: 'rotated-token',
      tokenType: 'Bearer',
      userId: 'user-1',
      tenantId: 'tenant-1',
      email: 'owner@example.com',
      fullName: 'Tenant Owner',
      roles: ['OWNER'],
      permissions: ['*'],
    }
    const me = {
      userId: 'user-1',
      tenantId: 'tenant-1',
      email: 'owner@example.com',
      roles: ['OWNER'],
      permissions: ['*'],
    }
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ message: 'Access token expired' }), { status: 401 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ data: auth }), { status: 200 }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ data: me }), { status: 200 }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(identityApi.me()).resolves.toEqual(me)

    expect(fetchMock).toHaveBeenCalledTimes(3)
    const [retryUrl, retryOptions] = fetchMock.mock.calls[2] as [string, RequestInit]
    expect(retryUrl).toBe('http://localhost:8080/identity-service/api/v1/auth/me')
    expect((retryOptions.headers as Record<string, string>).Authorization).toBe('Bearer rotated-token')
    expect(localStorage.getItem('jwt_token')).toBeNull()
  })

  it('downloads tenant audit events from the authenticated NDJSON export route', async () => {
    setAccessToken('access-token')
    localStorage.setItem('tenant_id', 'tenant-1')
    const fetchMock = vi.fn().mockResolvedValue(new Response('{"eventType":"order.created"}\n', {
      status: 200,
      headers: {
        'Content-Type': 'application/x-ndjson',
        'Content-Disposition': 'attachment; filename="audit-logs.ndjson"',
      },
    }))
    const createObjectUrl = vi.fn().mockReturnValue('blob:audit-export')
    const revokeObjectUrl = vi.fn()
    vi.stubGlobal('fetch', fetchMock)
    vi.stubGlobal('URL', { createObjectURL: createObjectUrl, revokeObjectURL: revokeObjectUrl })
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)

    await expect(extendedApi.exportAuditSiem()).resolves.toBeUndefined()

    expect(fetchMock).toHaveBeenCalledOnce()
    const [url, options] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('http://localhost:8080/audit-service/api/v1/audit-logs/export')
    expect(options.method).toBe('GET')
    expect((options.headers as Record<string, string>).Accept).toBe('application/x-ndjson')
    expect((options.headers as Record<string, string>)['X-Tenant-Id']).toBe('tenant-1')
    expect(createObjectUrl).toHaveBeenCalledWith(expect.any(Blob))
    await new Promise(resolve => window.setTimeout(resolve, 0))
    expect(revokeObjectUrl).toHaveBeenCalledWith('blob:audit-export')
  })

  it('requests rate-limit status from the identity service using the signed-in tenant path', async () => {
    setAccessToken('access-token')
    localStorage.setItem('tenant_id', 'tenant-1')
    const data = { tenantId: 'tenant-1', limit: 10000, remaining: 9000, resetAt: '2030-01-01T00:00:00Z' }
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({ data }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(extendedApi.getRateLimit()).resolves.toEqual(data)

    const [url, options] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('http://localhost:8080/identity-service/api/v1/rate-limits/tenant-1')
    expect(options.method).toBe('GET')
    expect((options.headers as Record<string, string>)['X-Tenant-Id']).toBe('tenant-1')
    expect((options.headers as Record<string, string>).Authorization).toBe('Bearer access-token')
  })
})
