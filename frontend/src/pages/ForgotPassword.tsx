import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import { useLanguage } from '../lib/i18n'

/** Demande d'un lien de réinitialisation. La réponse est la même que le compte existe ou non. */
export default function ForgotPassword() {
  const { t } = useLanguage()
  const [email, setEmail] = useState('')
  const [sent, setSent] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await api<void>('/v1/auth/forgot-password', { method: 'POST', body: JSON.stringify({ email: email.trim() }) })
      setSent(true)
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
          <p className="text-body-secondary small mb-4">{t('auth.forgotTitle')}</p>
          {sent ? (
            <div role="status" className="alert alert-success mb-3">
              {t('auth.resetSentBefore')} <strong>{email.trim()}</strong>{t('auth.resetSentAfter')}
            </div>
          ) : (
            <form onSubmit={submit}>
              {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
              <div className="mb-3">
                <label className="form-label" htmlFor="fp-email">{t('auth.emailAccount')}</label>
                <input id="fp-email" type="email" className="form-control" value={email} onChange={(e) => setEmail(e.target.value)} required autoFocus />
              </div>
              <button className="btn btn-primary w-100" disabled={busy}>{busy ? t('auth.sending') : t('auth.sendLink')}</button>
            </form>
          )}
          <Link to="/login" className="btn btn-link w-100 mt-2">{t('auth.backToLogin')}</Link>
        </div>
      </div>
    </div>
  )
}
