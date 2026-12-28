import { useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { allowedTargets, NEEDS_REASON, type Member, type MemberStatus } from '../lib/members'
import Modal from './Modal'
import { useLanguage, type TranslationKey } from '../lib/i18n'

const statusKey: Record<MemberStatus, TranslationKey> = { ACTIVE:'member.status.active', SUSPENDED:'member.status.suspended', RESIGNED:'member.status.resigned', EXCLUDED:'member.status.excluded', ARCHIVED:'member.status.archived' }

interface Props {
  member: Member
  initial?: MemberStatus
  onClose: () => void
  onSaved: (m: Member) => void
}

export default function MemberStatusModal({ member, initial, onClose, onSaved }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const targets = allowedTargets(member.status)
  const [status, setStatus] = useState<MemberStatus>(initial && targets.includes(initial) ? initial : targets[0])
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const needsReason = NEEDS_REASON.includes(status)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const saved = await api<Member>(
        `/v1/members/${member.id}/status`,
        { method: 'POST', body: JSON.stringify({ status, reason: reason.trim() || null }) },
        session?.token,
      )
      onSaved(saved)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal
      size="md"
      title={`${t('member.status.title')} ${member.firstName} ${member.lastName}`}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="status-form" className="btn btn-primary" disabled={busy}>
            {busy ? t('ui.saving') : t('member.status.confirm')}
          </button>
        </>
      }
    >
      <form id="status-form" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
        <p className="text-body-secondary">{t('member.status.current')} : <strong>{t(statusKey[member.status])}</strong></p>
        <div className="mb-3">
          <label className="form-label" htmlFor="s-new">{t('member.status.new')}</label>
          <select id="s-new" className="form-select" value={status} onChange={(e) => setStatus(e.target.value as MemberStatus)}>
            {targets.map((target) => (
              <option key={target} value={target}>{target === 'ACTIVE' && member.status === 'ARCHIVED' ? t('member.status.restore') : t(statusKey[target])}</option>
            ))}
          </select>
        </div>
        <div className="mb-2">
          <label className="form-label" htmlFor="s-reason">{t('member.status.reason')} {needsReason ? '*' : t('member.status.optional')}</label>
          <textarea id="s-reason" className="form-control" rows={3} value={reason} onChange={(e) => setReason(e.target.value)} required={needsReason} maxLength={500} />
        </div>
        {(status === 'ARCHIVED' || status === 'EXCLUDED' || status === 'RESIGNED') && (
          <div className="form-text">
            {t('member.status.blocked')}
          </div>
        )}
      </form>
    </Modal>
  )
}
