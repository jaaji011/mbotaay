import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api } from '../lib/api'
import { useLanguage } from '../lib/i18n'

/** Page ouverte depuis un lien d'invitation ou de réinitialisation : choisir son mot de passe. */
export default function SetPassword() {
  const { t } = useLanguage()
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [done, setDone] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (next.length < 10) return setError(t('auth.passwordTooShort'))
    if (next !== confirm) return setError(t('auth.passwordMismatch'))
    setBusy(true)
    setError(null)
    try {
      await api<void>('/v1/auth/reset-password', { method: 'POST', body: JSON.stringify({ token, newPassword: next }) })
      setDone(true)
    } catch (err) {
      setError(err instanceof Error ? err.message : t('auth.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mb-auth-bg d-flex align-items-center justify-content-center p-3">
      <div className="card shadow border-0 w-100" style={{ maxWidth: 420 }}>
        <div className="card-body p-4">
          <h1 className="h4 text-primary mb-1"><i className="bi bi-piggy-bank me-2" />Mbotaay</h1>
          <p className="text-body-secondary small mb-4">{t('auth.choosePassword')}</p>
          {done ? (
            <>
              <div role="status" className="alert alert-success">{t('auth.passwordSaved')}</div>
              <Link to="/login" className="btn btn-primary w-100">{t('auth.login')}</Link>
            </>
          ) : !token ? (
            <div role="alert" className="alert alert-danger mb-0">{t('auth.linkIncomplete')}</div>
          ) : (
            <form onSubmit={submit} noValidate>
              {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
              <div className="mb-3">
                <label className="form-label" htmlFor="sp-new">{t('auth.newPassword')}</label>
                <input id="sp-new" type="password" className="form-control" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} required autoFocus />
                <div className="form-text">{t('auth.passwordMin')}</div>
              </div>
              <div className="mb-3">
                <label className="form-label" htmlFor="sp-conf">{t('auth.confirmPassword')}</label>
                <input id="sp-conf" type="password" className="form-control" autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} required />
              </div>
              <button className="btn btn-primary w-100" disabled={busy}>{busy ? t('password.saving') : t('auth.savePassword')}</button>
            </form>
          )}
        </div>
      </div>
    </div>
  )
}
