import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { api, configureTokenRefresh, loadSession, saveSession, type Session, type Sex } from './api'

interface AuthCtx {
  session: Session | null
  /** Renvoie un défi si la double authentification est active (à compléter par verifyTwoFactor), sinon ouvre la session. */
  login: (email: string, password: string) => Promise<{ challengeToken: string } | null>
  verifyTwoFactor: (challengeToken: string, code: string) => Promise<void>
  /** Remplace la session par celle renvoyée par le serveur (après activation / désactivation de la double authentification). */
  adopt: (r: { token: string; userId: string; fullName: string; role: Session['role']; organizationId: string | null; mustChangePassword?: boolean; twoFactorEnrollmentRequired?: boolean }) => void
  register: (organizationName: string, adminFullName: string, email: string, password: string, sex: Sex | null) => Promise<void>
  logout: () => void
  /** Change SON mot de passe et remplace la session par le nouveau jeton. */
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>
  updateSex: (sex: Sex | null) => Promise<void>
  refreshPermissions: () => Promise<void>
}

const Ctx = createContext<AuthCtx | null>(null)

interface AuthResponse {
  token?: string
  twoFactorRequired?: boolean
  challengeToken?: string
  userId: string
  fullName: string
  sex?: Sex | null
  role: Session['role']
  organizationId: string | null
  mustChangePassword?: boolean
  twoFactorEnrollmentRequired?: boolean
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession)
  const sessionRef = useRef(session)
  sessionRef.current = session
  const refreshPermissions = useCallback(async () => {
    if (!session?.token || session.mustChangePassword) return
    try {
      const permissions = await api<NonNullable<Session['permissions']>>('/v1/me/permissions', {}, session.token)
      setSession(current => {
        if (!current || current.token !== session.token) return current
        const updated = { ...current, permissions }; saveSession(updated); return updated
      })
    } catch { /* l'API reste l'autorité; les droits par défaut servent à afficher l'interface hors connexion temporaire */ }
  }, [session?.token, session?.mustChangePassword])
  useEffect(() => { refreshPermissions() }, [refreshPermissions])
  useEffect(() => {
    if (!session?.token || session.mustChangePassword
      || !['PLATFORM_ADMIN', 'ORG_ADMIN', 'TREASURER'].includes(session.role)) return
    let active = true
    api<{ enabled: boolean }>('/v1/account/2fa', {}, session.token).then(status => {
      if (!active) return
      setSession(current => {
        if (!current || current.token !== session.token) return current
        const required = !status.enabled
        if (current.twoFactorEnrollmentRequired === required) return current
        const updated = { ...current, twoFactorEnrollmentRequired: required }
        sessionRef.current = updated; saveSession(updated); return updated
      })
    }).catch(() => { /* le filtre serveur garde les rôles sensibles en accès restreint */ })
    return () => { active = false }
  }, [session?.token, session?.role, session?.mustChangePassword])
  useEffect(() => {
    configureTokenRefresh(async () => {
      const before = sessionRef.current
      if (!before || before.mustChangePassword) return null
      try {
        const response = await fetch('/api/v1/auth/refresh', {
          method: 'POST', credentials: 'same-origin',
        })
        if (!response.ok) {
          if (response.status === 401 && sessionRef.current?.token === before.token) {
            sessionRef.current = null; saveSession(null); setSession(null)
          }
          return null
        }
        const renewed = await response.json() as AuthResponse
        const latest = sessionRef.current
        if (!latest || latest.token !== before.token) return latest?.token ?? null
        const updated = { ...latest, token: renewed.token as string,
          twoFactorEnrollmentRequired: renewed.twoFactorEnrollmentRequired === true }
        sessionRef.current = updated; saveSession(updated); setSession(updated)
        return updated.token
      } catch {
        return null
      }
    })
    return () => configureTokenRefresh(null)
  }, [])
  useEffect(() => {
    const onFocus = () => { void refreshPermissions() }
    const onVisible = () => { if (document.visibilityState === 'visible') void refreshPermissions() }
    window.addEventListener('focus',onFocus);document.addEventListener('visibilitychange',onVisible)
    return () => { window.removeEventListener('focus',onFocus);document.removeEventListener('visibilitychange',onVisible) }
  }, [refreshPermissions])

  const start = useCallback((r: AuthResponse) => {
    const s: Session = { token: r.token as string, userId: r.userId as string, fullName: r.fullName as string, sex: r.sex ?? null, role: r.role as Session['role'], organizationId: r.organizationId ?? null, mustChangePassword: r.mustChangePassword === true, twoFactorEnrollmentRequired: r.twoFactorEnrollmentRequired === true }
    sessionRef.current = s
    saveSession(s)
    setSession(s)
  }, [])

  const value = useMemo<AuthCtx>(
    () => ({
      session,
      refreshPermissions,
      login: async (email, password) => {
        const r = await api<AuthResponse>('/v1/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) })
        if (r.twoFactorRequired && r.challengeToken) return { challengeToken: r.challengeToken }
        start(r)
        return null
      },
      verifyTwoFactor: async (challengeToken, code) =>
        start(await api<AuthResponse>('/v1/auth/login/2fa', { method: 'POST', body: JSON.stringify({ challengeToken, code }) })),
      adopt: (r) => start(r),
      register: async (organizationName, adminFullName, email, password, sex) =>
        start(
          await api<AuthResponse>('/v1/auth/register', {
            method: 'POST',
            body: JSON.stringify({ organizationName, adminFullName, email, password, sex }),
          }),
        ),
      changePassword: async (currentPassword, newPassword) =>
        start(
          await api<AuthResponse>(
            '/v1/account/password',
            { method: 'POST', body: JSON.stringify({ currentPassword, newPassword }) },
            session?.token,
          ),
        ),
      updateSex: async (sex) => {
        const current = sessionRef.current
        if (!current) return
        await api<{ sex: Sex | null }>('/v1/account/profile', { method: 'PUT', body: JSON.stringify({ sex }) }, current.token)
        const updated = { ...current, sex }
        sessionRef.current = updated
        saveSession(updated)
        setSession(updated)
      },
      logout: () => {
        if (sessionRef.current && !sessionRef.current.mustChangePassword) {
          void fetch('/api/v1/auth/logout', { method: 'POST', credentials: 'same-origin', keepalive: true }).catch(() => {})
        }
        sessionRef.current = null
        saveSession(null)
        setSession(null)
      },
    }),
    [session, start, refreshPermissions],
  )
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>
}

export function useAuth() {
  const c = useContext(Ctx)
  if (!c) throw new Error('useAuth hors AuthProvider')
  return c
}
