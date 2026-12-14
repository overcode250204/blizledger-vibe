// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { identityApi, setAccessToken, setRealBeEnabled } from '@/lib/mockApi'
import { useAuthStore } from './authStore'

const auth = {
  accessToken: 'short-lived-access-token',
  tokenType: 'Bearer',
  userId: 'user-1',
  tenantId: 'tenant-1',
  email: 'owner@example.com',
  fullName: 'Tenant Owner',
  roles: ['OWNER'],
  permissions: ['*'],
}

const me = {
  userId: auth.userId,
  tenantId: auth.tenantId,
  email: auth.email,
  roles: auth.roles,
  permissions: auth.permissions,
}

describe('authentication store token handling', () => {
  afterEach(() => {
    localStorage.clear()
    setAccessToken(null)
    useAuthStore.setState({ user: null, loading: true })
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('keeps login access tokens in memory and sends them on protected requests', async () => {
    setRealBeEnabled(true)
    vi.spyOn(identityApi, 'login').mockResolvedValue(auth)
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ data: me }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await useAuthStore.getState().login(auth.email, 'correct-horse')
    expect(localStorage.getItem('jwt_token')).toBeNull()
    expect(localStorage.getItem('tenant_id')).toBe(auth.tenantId)

    await expect(identityApi.me()).resolves.toEqual(me)
    const [, options] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect((options.headers as Record<string, string>).Authorization).toBe(`Bearer ${auth.accessToken}`)
  })

  it('restores a page session through the HttpOnly refresh cookie without persisting the access token', async () => {
    setRealBeEnabled(true)
    localStorage.setItem('jwt_token', 'legacy-persisted-token')
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ data: auth }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ data: me }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }))
    vi.stubGlobal('fetch', fetchMock)

    await useAuthStore.getState().initialize()

    expect(useAuthStore.getState().user?.id).toBe(auth.userId)
    expect(localStorage.getItem('jwt_token')).toBeNull()
    expect(localStorage.getItem('tenant_id')).toBe(auth.tenantId)
    const [refreshUrl, refreshOptions] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(refreshUrl).toBe('http://localhost:8080/identity-service/api/v1/auth/refresh-token')
    expect(refreshOptions.credentials).toBe('include')
    const [, meOptions] = fetchMock.mock.calls[1] as [string, RequestInit]
    expect((meOptions.headers as Record<string, string>).Authorization).toBe(`Bearer ${auth.accessToken}`)
  })

  it('does not create an authenticated mock session for an anonymous visitor', async () => {
    setRealBeEnabled(false)

    await useAuthStore.getState().initialize()

    expect(useAuthStore.getState().user).toBeNull()
  })

  it('restores mock mode only after sign-in without storing its mock JWT', async () => {
    setRealBeEnabled(false)
    vi.spyOn(identityApi, 'login').mockResolvedValue(auth)

    await useAuthStore.getState().login(auth.email, 'mock-password')

    expect(localStorage.getItem('auth_mock_logged_in')).toBe('true')
    expect(localStorage.getItem('jwt_token')).toBeNull()
    useAuthStore.setState({ user: null, loading: true })
    await useAuthStore.getState().initialize()
    expect(useAuthStore.getState().user).not.toBeNull()
  })
})
