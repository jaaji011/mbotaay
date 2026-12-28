import { useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { NEEDS_REASON, type Tontine, type TontineStatus } from '../lib/tontines'
import Modal from './Modal'
import { useLanguage, type TranslationKey } from '../lib/i18n'

interface Props {
  tontine: Tontine
  onClose: () => void
  onSaved: (t: Tontine) => void
}

const HINT: Partial<Record<TontineStatus, TranslationKey>> = {
  ACTIVE: undefined,
  SUSPENDED: 'tontine.status.suspendedHint',
  CLOSED: 'tontine.status.closedHint',
}
const statusKey: Record<TontineStatus, TranslationKey> = {
  DRAFT:'tontine.status.draft', ACTIVE:'tontine.status.active', SUSPENDED:'tontine.status.suspended', CLOSED:'tontine.status.closed',
}
const actionKey: Record<TontineStatus, TranslationKey> = {
  DRAFT:'tontine.action.draft', ACTIVE:'tontine.action.active', SUSPENDED:'tontine.action.suspended', CLOSED:'tontine.action.closed',
}

export default function TontineStatusModal({ tontine, onClose, onSaved }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [status, setStatus] = useState<TontineStatus>(tontine.nextStatuses[0])
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const needsReason = NEEDS_REASON.includes(status)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const saved = await api<Tontine>(
        `/v1/tontines/${tontine.id}/status`,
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
      title={`${t('tontine.status.title')} « ${tontine.name} »`}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="tstatus-form" className={`btn ${status === 'CLOSED' ? 'btn-danger' : 'btn-primary'}`} disabled={busy}>
            {busy ? t('ui.saving') : t(actionKey[status])}
          </button>
        </>
      }
    >
      <form id="tstatus-form" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
        <p className="text-body-secondary">{t('tontine.status.current')} : <strong>{t(statusKey[tontine.status])}</strong></p>
        <div className="mb-3">
          <label className="form-label" htmlFor="ts-new">{t('tontine.status.action')}</label>
          <select id="ts-new" className="form-select" value={status} onChange={(e) => setStatus(e.target.value as TontineStatus)}>
            {tontine.nextStatuses.map((s) => <option key={s} value={s}>{t(actionKey[s])}</option>)}
          </select>
        </div>
        {HINT[status] && <div className={`alert ${status === 'CLOSED' ? 'alert-warning' : 'alert-info'} py-2 small`}>{t(HINT[status]!)}</div>}
        {tontine.status === 'DRAFT' && status === 'ACTIVE' && (
          <div className="form-text mb-3">{t('tontine.status.needsParticipant')}</div>
        )}
        {needsReason && (
          <div className="mb-2">
            <label className="form-label" htmlFor="ts-reason">{t('tontine.status.reason')} *</label>
            <textarea id="ts-reason" className="form-control" rows={3} value={reason} onChange={(e) => setReason(e.target.value)} required maxLength={500} />
          </div>
        )}
      </form>
    </Modal>
  )
}
