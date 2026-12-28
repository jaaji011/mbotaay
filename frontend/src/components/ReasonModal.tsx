import { useState, type FormEvent } from 'react'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

interface Props {
  title: string
  intro: string
  confirmLabel: string
  danger?: boolean
  onClose: () => void
  onConfirm: (reason: string) => Promise<void>
}

/** Demande un motif obligatoire avant une action sensible. */
export default function ReasonModal({ title, intro, confirmLabel, danger, onClose, onConfirm }: Props) {
  const { t } = useLanguage()
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onConfirm(reason.trim())
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
      setBusy(false)
    }
  }

  return (
    <Modal
      size="md"
      title={title}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.back')}</button>
          <button type="submit" form="reason-form" className={`btn ${danger ? 'btn-danger' : 'btn-primary'}`} disabled={busy || !reason.trim()}>
            {busy ? t('ui.saving') : confirmLabel}
          </button>
        </>
      }
    >
      <form id="reason-form" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
        <p>{intro}</p>
        <label className="form-label" htmlFor="reason">{t('ui.reason')} *</label>
        <textarea id="reason" className="form-control" rows={3} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} autoFocus required />
      </form>
    </Modal>
  )
}
