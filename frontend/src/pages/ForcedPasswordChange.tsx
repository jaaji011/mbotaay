import ChangePasswordForm from '../components/ChangePasswordForm'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

/** Écran plein page affiché tant que le mot de passe provisoire n'a pas été remplacé. */
export default function ForcedPasswordChange() {
  const { session, logout } = useAuth()
  const { t } = useLanguage()
  return (
    <div className="mb-auth-bg d-flex align-items-center justify-content-center p-3">
      <div className="card shadow border-0 w-100" style={{ maxWidth: 440 }}>
        <div className="card-body p-4">
          <h1 className="h4 text-primary mb-1"><i className="bi bi-piggy-bank me-2" />Mbotaay</h1>
          <p className="mb-1 fw-medium">{t('auth.hello')} {session?.fullName}</p>
          <p className="text-body-secondary small mb-4">
            {t('auth.forcedPasswordIntro')}
          </p>
          <ChangePasswordForm currentLabel="auth.temporaryPassword" />
          <button type="button" className="btn btn-link w-100 mt-2" onClick={logout}>{t('auth.logout')}</button>
        </div>
      </div>
    </div>
  )
}
