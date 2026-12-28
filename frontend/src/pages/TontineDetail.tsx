import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import ParticipantsPanel from '../components/ParticipantsPanel'
import PayoutsPanel from '../components/PayoutsPanel'
import InstallmentsPanel from '../components/InstallmentsPanel'
import { api, fcfa, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { STATUS_BADGE, type Tontine } from '../lib/tontines'
import { useLanguage, type TranslationKey } from '../lib/i18n'

const statusKey: Record<Tontine['status'], TranslationKey> = {
  DRAFT: 'tontine.status.draft', ACTIVE: 'tontine.status.active', SUSPENDED: 'tontine.status.suspended', CLOSED: 'tontine.status.closed',
}
const typeKey: Record<Tontine['type'], TranslationKey> = {
  ROTATIVE: 'tontine.type.rotative', DAILY: 'tontine.type.daily', WEEKLY: 'tontine.type.weekly', MONTHLY: 'tontine.type.monthly',
  SAVINGS: 'tontine.type.savings', FIXED: 'tontine.type.fixed', VARIABLE: 'tontine.type.variable', SPECIAL: 'tontine.type.special', MIXED: 'tontine.type.mixed',
}
const frequencyKey: Record<Tontine['frequency'], TranslationKey> = {
  DAILY: 'tontine.frequency.daily', WEEKLY: 'tontine.frequency.weekly', MONTHLY: 'tontine.frequency.monthly', YEARLY: 'tontine.frequency.yearly', FREE: 'tontine.frequency.free',
}

export default function TontineDetail() {
  const { id = '' } = useParams()
  const { session } = useAuth()
  const { t } = useLanguage()
  const [tontine, setTontine] = useState<Tontine | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)
  const [tab, setTab] = useState<'participants' | 'installments' | 'tours'>('participants')
  const [reload, setReload] = useState(0)

  useEffect(() => {
    let cancelled = false
    api<Tontine>(`/v1/tontines/${id}`, {}, session?.token)
      .then((t) => { if (!cancelled) { setTontine(t); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [id, reload, session?.token])

  const changed = (message: string) => { setFlash(message); setReload((n) => n + 1) }

  if (error) return <div role="alert" className="alert alert-danger">{error} <Link to="/tontines">{t('tontine.back')}</Link></div>
  if (!tontine) return <p className="text-body-secondary">{t('tontine.loading')}</p>

  const canWrite = hasPermission(session,'TONTINE_WRITE')
  return (
    <div className="d-flex flex-column gap-3">
      <div>
        <Link to="/tontines" className="small text-decoration-none"><i className="bi bi-arrow-left me-1" />{t('tontine.all')}</Link>
        <div className="d-flex flex-wrap align-items-center gap-2 mt-1">
          <h2 className="h4 mb-0">{tontine.name}</h2>
          <span className={`badge text-bg-${STATUS_BADGE[tontine.status]}`}>{t(statusKey[tontine.status])}</span>
        </div>
        <div className="text-body-secondary small">
          {t(typeKey[tontine.type])} · {t(frequencyKey[tontine.frequency])} ·{' '}
          {tontine.contributionAmountXof === null ? t('tontine.variable') : fcfa(tontine.contributionAmountXof)} ·{' '}
          {tontine.participants} {t('tontine.participants')} · {tontine.installments} {t('tontine.installments')}
        </div>
      </div>

      {flash && (
        <div className="alert alert-success d-flex justify-content-between align-items-center py-2 mb-0" role="status">
          <span>{flash}</span><button className="btn-close" aria-label={t('ui.close')} onClick={() => setFlash(null)} />
        </div>
      )}

      <div className="card border-0 shadow-sm">
        <div className="card-header bg-transparent">
          <ul className="nav nav-tabs card-header-tabs">
            <li className="nav-item"><button className={`nav-link ${tab === 'participants' ? 'active' : ''}`} onClick={() => setTab('participants')}>{t('tontine.participantsTab')}</button></li>
            <li className="nav-item"><button className={`nav-link ${tab === 'installments' ? 'active' : ''}`} onClick={() => setTab('installments')}>{t('tontine.installmentsTab')}</button></li>
            <li className="nav-item"><button className={`nav-link ${tab === 'tours' ? 'active' : ''}`} onClick={() => setTab('tours')}>{t('tontine.payoutsTab')}</button></li>
          </ul>
        </div>
        <div className="card-body">
          {tab === 'participants'
            ? <ParticipantsPanel tontineId={id} closed={tontine.status === 'CLOSED'} canWrite={canWrite} onChanged={changed} />
            : tab === 'installments'
              ? <InstallmentsPanel tontine={tontine} canWrite={canWrite} onChanged={changed} />
              : <PayoutsPanel tontineId={id} active={tontine.status === 'ACTIVE'} onChanged={changed} />}
        </div>
      </div>
    </div>
  )
}
