import { useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { move, type Rotation } from '../lib/payouts'
import AddParticipantModal from './AddParticipantModal'
import { useLanguage } from '../lib/i18n'

interface Props {
  tontineId: string
  closed: boolean
  canWrite: boolean
  /** appelé après toute modification (pour rafraîchir l'en-tête) */
  onChanged: (message: string) => void
}

export default function ParticipantsPanel({ tontineId, closed, canWrite, onChanged }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [rotation, setRotation] = useState<Rotation | null>(null)
  const [order, setOrder] = useState<string[]>([])   // ordre local (mode manuel), identifiants de membres
  const [dirty, setDirty] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [adding, setAdding] = useState(false)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    let cancelled = false
    api<Rotation>(`/v1/tontines/${tontineId}/rotation`, {}, session?.token)
      .then((r) => {
        if (cancelled) return
        setRotation(r)
        setOrder(r.participants.filter((p) => p.status === 'ACTIVE').map((p) => p.memberId))
        setDirty(false)
        setError(null)
      })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [tontineId, reload, session?.token])

  if (!rotation) return error ? <div role="alert" className="alert alert-danger">{error}</div> : <p className="text-body-secondary">{t('payouts.loading')}</p>

  const byId = new Map(rotation.participants.map((p) => [p.memberId, p]))
  const active = order.map((id) => byId.get(id)!).filter(Boolean)
  const left = rotation.participants.filter((p) => p.status === 'LEFT')
  const editable = canWrite && !closed && !rotation.locked
  const manual = rotation.mode === 'MANUAL'

  async function run(fn: () => Promise<unknown>, message: string) {
    setBusy(true)
    setError(null)
    try {
      await fn()
      setReload((n) => n + 1)
      onChanged(message)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  const save = () => run(() => api(`/v1/tontines/${tontineId}/rotation`, { method: 'PUT', body: JSON.stringify({ memberIds: order }) }, session?.token), t('participants.orderSaved'))
  const draw = () => run(() => api(`/v1/tontines/${tontineId}/rotation/draw`, { method: 'POST' }, session?.token), t('participants.orderDrawn'))

  return (
    <div>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}

      <div className="d-flex flex-wrap gap-2 justify-content-between align-items-center mb-3">
        <p className="mb-0 text-body-secondary">
          {t('participants.order')} : <strong>{manual ? t('participants.manual') : t('participants.automatic')}</strong>
          {rotation.locked && <span className="ms-2 badge text-bg-secondary"><i className="bi bi-lock me-1" />{t('participants.locked')}</span>}
        </p>
        {canWrite && !closed && (
          <div className="d-flex gap-2">
            <button className="btn btn-outline-primary btn-sm" onClick={() => setAdding(true)} disabled={busy}>
              <i className="bi bi-person-plus me-1" />{t('participants.add')}
            </button>
            {editable && !manual && active.length > 0 && (
              <button className="btn btn-primary btn-sm" onClick={draw} disabled={busy}>
                <i className="bi bi-shuffle me-1" />{active.some((p) => p.rotationOrder !== null) ? t('participants.drawAgain') : t('participants.draw')}
              </button>
            )}
            {editable && manual && (
              <button className="btn btn-primary btn-sm" onClick={save} disabled={busy || !dirty}>{t('participants.save')}</button>
            )}
          </div>
        )}
      </div>

      <div className="table-responsive">
        <table className="table align-middle">
          <thead className="table-light">
            <tr>
              <th style={{ width: 70 }}>{t('participants.rank')}</th><th>{t('participants.participant')}</th><th className="d-none d-md-table-cell">{t('participants.memberNumber')}</th>
              <th className="d-none d-md-table-cell">{t('participants.phone')}</th>{editable && manual && <th className="text-end">{t('participants.orderColumn')}</th>}
            </tr>
          </thead>
          <tbody>
            {active.map((p, i) => (
              <tr key={p.memberId}>
                <td>{manual && dirty ? i + 1 : p.rotationOrder ?? <span className="text-body-secondary">—</span>}</td>
                <td className="fw-medium">{p.fullName}</td>
                <td className="d-none d-md-table-cell">{p.memberNumber}</td>
                <td className="d-none d-md-table-cell">{p.phone}</td>
                {editable && manual && (
                  <td className="text-end text-nowrap">
                    <button className="btn btn-sm btn-light me-1" aria-label={`${t('participants.moveUp')} ${p.fullName}`} disabled={i === 0 || busy}
                      onClick={() => { setOrder(move(order, i, i - 1).slice()); setDirty(true) }}><i className="bi bi-arrow-up" /></button>
                    <button className="btn btn-sm btn-light" aria-label={`${t('participants.moveDown')} ${p.fullName}`} disabled={i === active.length - 1 || busy}
                      onClick={() => { setOrder(move(order, i, i + 1).slice()); setDirty(true) }}><i className="bi bi-arrow-down" /></button>
                  </td>
                )}
              </tr>
            ))}
            {active.length === 0 && <tr><td colSpan={5} className="text-center text-body-secondary py-4">{t('participants.empty')}</td></tr>}
          </tbody>
        </table>
      </div>
      {left.length > 0 && <p className="small text-body-secondary">{left.length} {t('participants.former')}</p>}
      {!manual && !rotation.locked && active.some((p) => p.rotationOrder === null) && active.length > 0 && (
        <div className="alert alert-warning py-2 small">{t('participants.orderMissing')}</div>
      )}

      {adding && (
        <AddParticipantModal
          tontineId={tontineId}
          existing={new Set(rotation.participants.map((p) => p.memberId))}
          onClose={() => setAdding(false)}
          onAdded={(count) => { setAdding(false); setReload((n) => n + 1); onChanged(`${count} ${t('participants.addedMany')}`) }}
        />
      )}
    </div>
  )
}
