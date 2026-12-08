import { useState, type FormEvent } from 'react'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

interface Props {
  /** appelé après un changement réussi */
  onDone?: () => void
  currentLabel?: 'password.current' | 'auth.temporaryPassword'
}

export default function ChangePasswordForm({ onDone, currentLabel = 'password.current' }: Props) {
  const { changePassword } = useAuth()
  const { t } = useLanguage()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (next.length < 10) return setError(t('password.tooShort'))
    if (next === current) return setError(t('password.mustDiffer'))
    if (next !== confirm) return setError(t('password.confirmMismatch'))
    setBusy(true)
    setError(null)
    try {
      await changePassword(current, next)
      setCurrent(''); setNext(''); setConfirm('')
      onDone?.()
    } catch (err) {
      setError(err instanceof Error ? err.message : t('auth.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} noValidate>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      <div className="mb-3">
        <label className="form-label" htmlFor="pw-cur">{t(currentLabel)}</label>
        <input id="pw-cur" type="password" className="form-control" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required />
      </div>
      <div className="mb-3">
        <label className="form-label" htmlFor="pw-new">{t('password.new')}</label>
        <input id="pw-new" type="password" className="form-control" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} required />
        <div className="form-text">{t('auth.passwordMin')}</div>
      </div>
      <div className="mb-3">
        <label className="form-label" htmlFor="pw-conf">{t('password.confirmNew')}</label>
        <input id="pw-conf" type="password" className="form-control" autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} required />
      </div>
      <button className="btn btn-primary" disabled={busy}>{busy ? t('password.saving') : t('password.change')}</button>
    </form>
  )
}
