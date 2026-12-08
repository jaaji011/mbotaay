import { useEffect, useState, type FormEvent } from 'react'
import type { Sex } from '../lib/api'
import TwoFactorPanel from '../components/TwoFactorPanel'
import ChangePasswordForm from '../components/ChangePasswordForm'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'
import OrganizationBrandingForm from '../components/OrganizationBrandingForm'
import SubscriptionBillingPanel from '../components/SubscriptionBillingPanel'
import { hasPermission } from '../lib/api'
import { roleTranslationKey } from '../lib/users'

export default function Account() {
  const { session, updateSex } = useAuth()
  const { t } = useLanguage()
  const [done, setDone] = useState(false)
  const [sex, setSex] = useState<Sex | ''>(session?.sex ?? '')
  const [sexBusy, setSexBusy] = useState(false)
  const [sexNotice, setSexNotice] = useState('')
  const [sexError, setSexError] = useState('')
  useEffect(() => setSex(session?.sex ?? ''), [session?.sex])
  async function saveSex(event: FormEvent) {
    event.preventDefault()
    setSexBusy(true); setSexNotice(''); setSexError('')
    try { await updateSex(sex || null); setSexNotice(t('account.sexSaved')) }
    catch (error) { setSexError(error instanceof Error ? error.message : t('account.sexSaveFailed')) }
    finally { setSexBusy(false) }
  }
  return (
    <div className="d-flex flex-column gap-3">
    <div className="card border-0 shadow-sm" style={{ maxWidth: 520 }}>
      <div className="card-body">
        <p className="mb-1 fw-medium">{session?.fullName}</p>
        <p className="text-body-secondary small">{session ? t(roleTranslationKey(session.role, session.sex)) : ''}</p>
        <form onSubmit={saveSex} className="mb-4">
          <label className="form-label" htmlFor="account-sex">{t('account.sex')}</label>
          <p className="form-text">{t('account.sexHelp')}</p>
          <div className="d-flex flex-wrap gap-2"><select id="account-sex" className="form-select" style={{ maxWidth: 260 }} value={sex} onChange={(event) => setSex(event.target.value as Sex | '')}>
            <option value="">{t('account.sexUnspecified')}</option><option value="F">{t('member.form.female')}</option><option value="M">{t('member.form.male')}</option>
          </select><button className="btn btn-outline-primary" disabled={sexBusy}>{sexBusy ? t('account.sexSaving') : t('account.sexSave')}</button></div>
          {sexNotice && <div className="small text-success mt-2" role="status">{sexNotice}</div>}{sexError && <div className="small text-danger mt-2" role="alert">{sexError}</div>}
        </form>
        <h2 className="h6 mb-3">{t('account.changePassword')}</h2>
        {done && <div className="alert alert-success py-2" role="status">{t('account.passwordChanged')}</div>}
        <ChangePasswordForm onDone={() => setDone(true)} />
      </div>
    </div>
    {!session?.mustChangePassword && <TwoFactorPanel />}
    {session?.role === 'ORG_ADMIN' && !session.twoFactorEnrollmentRequired && <SubscriptionBillingPanel />}
    {!session?.twoFactorEnrollmentRequired && session && hasPermission(session, 'ORG_SETTINGS') && <section className="card border-0 shadow-sm" style={{ maxWidth: 680 }}>
      <div className="card-body"><h2 className="h6 mb-3">{t('account.branding')}</h2><OrganizationBrandingForm /></div>
    </section>}
    </div>
  )
}
