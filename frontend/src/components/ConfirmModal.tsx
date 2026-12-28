import { useState, type ReactNode } from 'react'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

/** Confirmation simple avant une action : affiche l'erreur du serveur sans fermer la fenêtre. */
export default function ConfirmModal({ title, text, children, confirmLabel, onClose, onConfirm }: {
  title: string; text: string; children?: ReactNode; confirmLabel: string; onClose: () => void; onConfirm: () => Promise<void>
}) {
  const { t } = useLanguage()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  async function go() {
    setBusy(true)
    setError(null)
    try { await onConfirm() } catch (err) { setError(err instanceof Error ? err.message : 'Erreur inconnue'); setBusy(false) }
  }
  return (
    <Modal size="md" title={title} onClose={onClose}
      footer={<><button className="btn btn-light" onClick={onClose}>{t('ui.back')}</button>
        <button className="btn btn-primary" onClick={go} disabled={busy}>{busy ? t('ui.saving') : confirmLabel}</button></>}>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      <p>{text}</p>{children}
    </Modal>
  )
}
