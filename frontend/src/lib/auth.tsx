import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { api, configureTokenRefresh, loadSession, saveSession, type Session, type Sex } from './api'

interface AuthCtx {
  session: Session | null
  ready: boolean
  /** Connexion provisoire par adresse e-mail et mot de passe. */
  login: (email: string, password: string) => Promise<string | null>
  verifyAdmin: (challenge: string, code: string) => Promise<void>
  /** Remplace la session par celle renvoyée par le serveur. */
  adopt: (r: { token: string; userId: string; fullName: string; role: Session['role']; organizationId: string | null; mustChangePassword?: boolean }) => void
  register: (organizationName: string, adminFullName: string, email: string, password: string, sex: Sex | null, verificationCode: string) => Promise<void>
  logout: () => void
  /** Change SON mot de passe et remplace la session par le nouveau jeton. */
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>
  updateSex: (sex: Sex | null) => Promise<void>
  refreshPermissions: () => Promise<void>
}

const Ctx = createContext<AuthCtx | null>(null)

interface AuthResponse {
  challengeToken?: string
  token?: string
  userId: string
  fullName: string
  sex?: Sex | null
  role: Session['role']
  organizationId: string | null
  mustChangePassword?: boolean
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession)
  const [ready, setReady] = useState(false)
  const sessionRef = useRef(session)
  const sessionRestore = useRef<Promise<AuthResponse | null> | null>(null)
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
        const updated = { ...latest, token: renewed.token as string }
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
    const s: Session = { token: r.token as string, userId: r.userId as string, fullName: r.fullName as string, sex: r.sex ?? null, role: r.role as Session['role'], organizationId: r.organizationId ?? null, mustChangePassword: r.mustChangePassword === true }
    sessionRef.current = s
    saveSession(s)
    setSession(s)
  }, [])

  // Après un rechargement, restaure la session par le cookie HttpOnly. Aucun
  // jeton d'accès n'est relu depuis le stockage accessible au JavaScript.
  useEffect(() => {
    let cancelled = false
    // React StrictMode remonte les effets une fois en développement. Partager
    // cette rotation empêche le deuxième effet de réutiliser le cookie consommé.
    if (!sessionRestore.current) {
      sessionRestore.current = fetch('/api/v1/auth/refresh', { method: 'POST', credentials: 'same-origin' })
        .then(async response => response.ok ? await response.json() as AuthResponse : null)
        .catch(() => null)
    }
    sessionRestore.current
      .then(restored => { if (!cancelled && restored) start(restored) })
      .finally(() => { if (!cancelled) setReady(true) })
    return () => { cancelled = true }
  }, [start])

  const value = useMemo<AuthCtx>(
    () => ({
      session,
      ready,
      refreshPermissions,
      login: async (email, password) => {
        const r = await api<AuthResponse>('/v1/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) })
        if (r.challengeToken) return r.challengeToken
        start(r)
        return null
      },
      verifyAdmin: async (challenge, code) => start(await api<AuthResponse>('/v1/auth/login/admin-code', {
        method: 'POST', body: JSON.stringify({ challengeToken: challenge, code }),
      })),
      adopt: (r) => start(r),
      register: async (organizationName, adminFullName, email, password, sex, verificationCode) => {
        const r = await api<AuthResponse>('/v1/auth/register', {
          method: 'POST',
          body: JSON.stringify({ organizationName, adminFullName, email, verificationCode, password, sex }),
        })
        start(r)
      },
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
    [session, ready, start, refreshPermissions],
  )
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>
}

export function useAuth() {
  const c = useContext(Ctx)
  if (!c) throw new Error('useAuth hors AuthProvider')
  return c
}
