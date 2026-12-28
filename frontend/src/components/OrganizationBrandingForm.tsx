import { useEffect, useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { applyBrandColor, type OrganizationBranding } from '../lib/branding'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

export default function OrganizationBrandingForm() {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [branding, setBranding] = useState<OrganizationBranding | null>(null)
  const [color, setColor] = useState('#0f766e')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    if (!session?.token) return
    api<OrganizationBranding>('/v1/organization/branding', {}, session.token)
      .then((result) => { setBranding(result); setColor(result.primaryColor); applyBrandColor(result.primaryColor) })
      .catch((e: Error) => setError(e.message))
  }, [session?.token])

  const save = async (event: FormEvent) => {
    event.preventDefault()
    if (!session?.token) return
    setBusy(true); setError(''); setMessage('')
    try {
      const result = await api<OrganizationBranding>('/v1/organization/branding', {
        method: 'PUT', body: JSON.stringify({ primaryColor: color }),
      }, session.token)
      setBranding(result); setColor(result.primaryColor); applyBrandColor(result.primaryColor)
      setMessage(t('branding.updated'))
    } catch (e) { setError((e as Error).message) }
    finally { setBusy(false) }
  }

  if (!session || !branding) return error ? <div className="alert alert-danger mb-0">{error}</div> : <div className="text-body-secondary">{t('branding.loading')}</div>

  return <form onSubmit={save}>
    <p className="text-body-secondary">{t('branding.description')} {branding.organizationName} {t('branding.inApp')}</p>
    {message && <div className="alert alert-success py-2" role="status">{message}</div>}
    {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
    <div className="d-flex flex-wrap align-items-end gap-3">
      <label className="form-label mb-0">{t('branding.primary')}
        <input className="form-control form-control-color d-block mt-1" type="color" value={color} onChange={(e) => { setColor(e.target.value); applyBrandColor(e.target.value) }} aria-label={t('branding.choose')} />
      </label>
      <span className="small text-body-secondary">{color.toUpperCase()}</span>
      <button type="submit" className="btn btn-primary" disabled={busy || color === branding.primaryColor}>{busy ? t('branding.saving') : t('branding.save')}</button>
    </div>
  </form>
}
