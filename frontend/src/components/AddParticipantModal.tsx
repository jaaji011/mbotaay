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
  onAdded: (name: string) => void
}

export default function AddParticipantModal({ tontineId, existing, onClose, onAdded }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [candidates, setCandidates] = useState<MemberPage['content'] | null>(null)
  const [memberId, setMemberId] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    api<MemberPage>('/v1/members?status=ACTIVE&size=200&sort=lastName', {}, session?.token)
      .then((p) => { if (!cancelled) setCandidates(p.content.filter((m) => !existing.has(m.id))) })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [existing, session?.token])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await api<void>(`/v1/tontines/${tontineId}/participants`, { method: 'POST', body: JSON.stringify({ memberId }) }, session?.token)
      const m = candidates?.find((c) => c.id === memberId)
      onAdded(m ? `${m.firstName} ${m.lastName}` : 'Le membre')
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
          <button type="submit" form="add-participant" className="btn btn-primary" disabled={busy || !memberId}>{t('participants.add')}</button>
        </>
      }
    >
      <form id="add-participant" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
        {candidates && candidates.length === 0 && <p className="text-body-secondary mb-0">{t('participants.allActive')}</p>}
        {(!candidates || candidates.length > 0) && (
          <>
            <label className="form-label" htmlFor="ap-member">{t('participants.activeMember')}</label>
            <select id="ap-member" className="form-select" value={memberId} onChange={(e) => setMemberId(e.target.value)} required>
              <option value="">{candidates ? t('participants.choose') : t('payouts.loading')}</option>
              {candidates?.map((m) => <option key={m.id} value={m.id}>{m.lastName} {m.firstName} — {m.memberNumber}</option>)}
            </select>
            <div className="form-text">{t('participants.addLast')}</div>
          </>
        )}
      </form>
    </Modal>
  )
}
