import { create } from 'zustand'
import { SessionUser } from '@/types'
import { identityApi, isRealBeEnabled, setAccessToken } from '@/lib/mockApi'
import type { AuthResponse } from '@/lib/mockApi'

function installAuthResponse(res: AuthResponse, fallbackName: string): SessionUser {
  if (!res.accessToken || !res.userId || !res.tenantId || !res.email) {
    throw new Error('The identity service returned an incomplete authenticated session.')
  }
  localStorage.removeItem('auth_logged_out')
  persistMockSessionState()
  setAccessToken(res.accessToken)
  localStorage.removeItem('jwt_token')
  localStorage.setItem('tenant_id', res.tenantId)
  return {
    id: res.userId,
    fullName: res.fullName || fallbackName,
    email: res.email,
    role: res.roles?.[0] || 'Owner',
    tenant: { id: res.tenantId, name: fallbackName, plan: 'Enterprise' },
    permissions: res.permissions || [],
  }
}

function persistMockSessionState() {
  if (isRealBeEnabled()) {
    localStorage.removeItem('auth_mock_logged_in')
  } else {
    localStorage.setItem('auth_mock_logged_in', 'true')
  }
}

type AuthState = {
  user: SessionUser | null
  loading: boolean
  login: (email: string, password?: string) => Promise<AuthResponse>
  verifyMfaChallenge: (challengeId: string, code: string) => Promise<void>
  loginSso: (provider: string, code: string, state: string, nonce: string, codeVerifier: string) => Promise<void>
  registerTenant: (businessName: string, email: string, password?: string) => Promise<void>
  logout: () => Promise<void>
  initialize: () => Promise<void>
}

export const useAuthStore = create<AuthState>((set) => ({
  user: null,
  loading: true,
  login: async (email: string, password?: string) => {
    set({ loading: true })
    try {
      const res = await identityApi.login(email, password)
      if (res.mfaRequired) {
        if (!res.mfaChallengeId || !res.mfaExpiresAt) {
          throw new Error('The identity service returned an incomplete MFA challenge.')
        }
        return res
      }
      set({ user: installAuthResponse(res, email.split('@')[0]) })
      return res
    } finally {
      set({ loading: false })
    }
  },
  verifyMfaChallenge: async (challengeId: string, code: string) => {
    set({ loading: true })
    try {
      const res = await identityApi.verifyLoginMfa(challengeId, code)
      if (res.mfaRequired) throw new Error('The MFA challenge was not completed.')
      set({ user: installAuthResponse(res, res.email?.split('@')[0] || 'BizLedger User') })
    } finally {
      set({ loading: false })
    }
  },
  loginSso: async (provider: string, code: string, state: string, nonce: string, codeVerifier: string) => {
    set({ loading: true })
    try {
      const res = await identityApi.ssoLogin(provider, code, state, nonce, codeVerifier)
      set({ user: installAuthResponse(res, 'SSO User') })
    } finally {
      set({ loading: false })
    }
  },
  registerTenant: async (businessName: string, email: string, password?: string) => {
    set({ loading: true })
    try {
      const res = await identityApi.registerTenant(businessName, email, password)
      set({ user: installAuthResponse(res, businessName || email.split('@')[0]) })
    } finally {
      set({ loading: false })
    }
  },
  logout: async () => {
    localStorage.setItem('auth_logged_out', 'true')
    try {
      await identityApi.logout()
    } finally {
      setAccessToken(null)
      localStorage.removeItem('jwt_token')
      localStorage.removeItem('tenant_id')
      localStorage.removeItem('auth_mock_logged_in')
      set({ user: null })
    }
  },
  initialize: async () => {
    if (localStorage.getItem('auth_logged_out') === 'true') {
      setAccessToken(null)
      localStorage.removeItem('jwt_token')
      localStorage.removeItem('tenant_id')
      localStorage.removeItem('auth_mock_logged_in')
      set({ user: null, loading: false })
      return
    }
    setAccessToken(null)
    localStorage.removeItem('jwt_token')
    if (!isRealBeEnabled() && localStorage.getItem('auth_mock_logged_in') !== 'true') {
      set({ user: null, loading: false })
      return
    }
    if (isRealBeEnabled()) {
      try {
        const refreshed = await identityApi.refresh()
        if (!refreshed.accessToken || !refreshed.tenantId) {
          throw new Error('The identity service did not return an active session.')
        }
        setAccessToken(refreshed.accessToken)
        localStorage.setItem('tenant_id', refreshed.tenantId)
      } catch {
        localStorage.removeItem('tenant_id')
        set({ user: null, loading: false })
        return
      }
    }
    try {
      const me = await identityApi.me()
      localStorage.setItem('tenant_id', me.tenantId)
      set({
        user: {
          id: me.userId,
          fullName: me.email.split('@')[0],
          email: me.email,
          role: me.roles?.[0] || 'Owner',
          tenant: { id: me.tenantId, name: 'BizLedger Member Office', plan: 'Enterprise' },
          permissions: me.permissions || [],
        },
      })
    } catch {
      setAccessToken(null)
      localStorage.removeItem('jwt_token')
      localStorage.removeItem('tenant_id')
      set({ user: null })
    } finally {
      set({ loading: false })
    }
  },
}))
