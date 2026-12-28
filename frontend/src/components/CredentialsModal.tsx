import { useState } from 'react'
import { useLanguage } from '../lib/i18n'
import { ROLE_TRANSLATION_KEY, type Credentials } from '../lib/users'
import Modal from './Modal'

interface Props {
  credentials: Credentials
  /** « création » ou « réinitialisation » */
  reason: 'created' | 'reset'
  onClose: () => void
}

/** Affiche le mot de passe provisoire UNE seule fois : à fermer, il n'est plus récupérable. */
export default function CredentialsModal({ credentials, reason, onClose }: Props) {
  const { t } = useLanguage()
  const [copied, setCopied] = useState(false)
  const { user, temporaryPassword, invitationSent } = credentials

  async function copy() {
    try {
      await navigator.clipboard.writeText(temporaryPassword ?? '')
      setCopied(true)
    } catch {
      setCopied(false)   // presse-papiers indisponible : la personne recopie à la main
    }
  }

  if (invitationSent) {
    return (
      <Modal size="md" title={t('users.invitationSent')} onClose={onClose} footer={<button className="btn btn-primary" onClick={onClose}>{t('users.close')}</button>}>
        <p>
          {t('users.invitationEmailBefore')} <strong>{user.email}</strong> {t('users.invitationEmailAfter')}
        </p>
        <div className="alert alert-info py-2 small mb-0">
          {t('users.invitationLinkHelp')}
        </div>
      </Modal>
    )
  }

  return (
    <Modal size="md" title={reason === 'created' ? t('users.accessCreated') : t('users.passwordReset')} onClose={onClose}
      footer={<button className="btn btn-primary" onClick={onClose}>{t('users.notedPassword')}</button>}>
      <p>
        {t('users.shareCredentialsBefore')} <strong>{user.fullName}</strong> ({t(ROLE_TRANSLATION_KEY[user.role])}) {t('users.shareCredentialsAfter')}
      </p>
      <dl className="row mb-3">
        <dt className="col-4">{t('users.loginId')}</dt><dd className="col-8">{user.email}</dd>
        <dt className="col-4">{t('users.password')}</dt>
        <dd className="col-8 d-flex align-items-center gap-2">
          <code className="fs-5 user-select-all" data-testid="temp-password">{temporaryPassword}</code>
          <button className="btn btn-sm btn-light" onClick={copy} aria-label={t('users.copyPassword')}>
            <i className={`bi ${copied ? 'bi-check2' : 'bi-clipboard'}`} />
          </button>
        </dd>
      </dl>
      <div className="alert alert-warning py-2 small mb-0">
        <i className="bi bi-exclamation-triangle me-1" />
        {t('users.passwordNeverShown')} {t('users.passwordMustChange')}
      </div>
    </Modal>
  )
}
