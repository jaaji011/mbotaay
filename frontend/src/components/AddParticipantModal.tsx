import { useEffect, useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import type { MemberPage } from '../lib/members'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

interface Props {
  tontineId: string
  /** membres déjà inscrits (on ne les propose plus) */
  existing: Set<string>
  onClose: () => void
  onAdded: (count: number) => void
}

export default function AddParticipantModal({ tontineId, existing, onClose, onAdded }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [candidates, setCandidates] = useState<MemberPage['content'] | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    api<MemberPage>('/v1/members?status=ACTIVE&size=200&sort=lastName', {}, session?.token)
      .then((p) => { if (!cancelled) setCandidates(p.content.filter((m) => !existing.has(m.id))) })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [existing, session?.token])

  function toggleAll() {
    if (!candidates) return
    setSelectedIds(selectedIds.size === candidates.length ? new Set() : new Set(candidates.map((m) => m.id)))
  }

  function toggleMember(id: string) {
    setSelectedIds((current) => {
      const next = new Set(current)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await api<void>(`/v1/tontines/${tontineId}/participants/bulk`, { method: 'POST', body: JSON.stringify({ memberIds: [...selectedIds] }) }, session?.token)
      onAdded(selectedIds.size)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
      setBusy(false)
    }
  }

  return (
    <Modal
      size="md"
      title={t('participants.add')}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="add-participant" className="btn btn-primary" disabled={busy || selectedIds.size === 0}>{busy ? t('participants.adding') : `${t('participants.addSelected')} (${selectedIds.size})`}</button>
        </>
      }
    >
      <form id="add-participant" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
        {candidates && candidates.length === 0 && <p className="text-body-secondary mb-0">{t('participants.allActive')}</p>}
        {(!candidates || candidates.length > 0) && (
          <>
            <div className="d-flex justify-content-between align-items-center mb-2">
              <span className="small text-body-secondary">{selectedIds.size} {t('participants.selectedCount')}</span>
              <button type="button" className="btn btn-sm btn-outline-primary" onClick={toggleAll}>{selectedIds.size === candidates?.length ? t('participants.deselectAll') : t('participants.selectAll')}</button>
            </div>
            <div className="border rounded p-2" style={{ maxHeight: 'min(50vh, 360px)', overflowY: 'auto' }}>
              {candidates?.map((m) => <label key={m.id} className="form-check d-flex align-items-start gap-2 py-2 px-1 border-bottom">
                <input className="form-check-input mt-1" type="checkbox" checked={selectedIds.has(m.id)} onChange={() => toggleMember(m.id)} />
                <span><strong>{m.firstName} {m.lastName}</strong><small className="d-block text-body-secondary">{m.memberNumber}</small></span>
              </label>)}
            </div>
            <div className="form-text">{t('participants.addLast')}</div>
          </>
        )}
      </form>
    </Modal>
  )
}
