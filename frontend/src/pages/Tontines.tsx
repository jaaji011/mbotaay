import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import Modal from '../components/Modal'
import TontineFormModal from '../components/TontineFormModal'
import TontineStatusModal from '../components/TontineStatusModal'
import { api, fcfa, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import {
  STATUS_BADGE, type PenaltyRule, type Tontine, type TontineStatus,
} from '../lib/tontines'
import { useLanguage, type TranslationKey } from '../lib/i18n'

const ORDER: TontineStatus[] = ['ACTIVE', 'DRAFT', 'SUSPENDED', 'CLOSED']
const statusKey: Record<TontineStatus, TranslationKey> = { DRAFT:'tontine.status.draft', ACTIVE:'tontine.status.active', SUSPENDED:'tontine.status.suspended', CLOSED:'tontine.status.closed' }
const typeKey: Record<Tontine['type'], TranslationKey> = {
  ROTATIVE:'tontine.type.rotative', DAILY:'tontine.type.daily', WEEKLY:'tontine.type.weekly', MONTHLY:'tontine.type.monthly', SAVINGS:'tontine.type.savings',
  FIXED:'tontine.type.fixed', VARIABLE:'tontine.type.variable', SPECIAL:'tontine.type.special', MIXED:'tontine.type.mixed',
}
const frequencyKey: Record<Tontine['frequency'], TranslationKey> = {
  DAILY:'tontine.frequency.daily', WEEKLY:'tontine.frequency.weekly', MONTHLY:'tontine.frequency.monthly', YEARLY:'tontine.frequency.yearly', FREE:'tontine.frequency.free',
}
const periodKey: Record<PenaltyRule['period'], TranslationKey> = { ONCE:'tontine.form.once', DAILY:'tontine.form.dailyPeriod', WEEKLY:'tontine.form.weeklyPeriod' }

function translatedPenalty(rule: PenaltyRule | null, t: (key: TranslationKey) => string, locale: string) {
  if (!rule) return t('tontine.list.noPenalty')
  const value = rule.type === 'PERCENT' ? `${rule.value / 100} %` : `${new Intl.NumberFormat(locale).format(rule.value)} FCFA`
  const grace = rule.graceDays > 0 ? `, ${t('tontine.list.graceAfter')} ${rule.graceDays} ${t('tontine.list.graceDays')}` : ''
  const max = rule.maxPeriods > 0 ? `, ${t('tontine.list.capped')} ${rule.maxPeriods} ${t('tontine.list.periods')}` : ''
  return `${value} ${t(periodKey[rule.period])}${grace}${max}`
}

export default function Tontines() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const canWrite = hasPermission(session,'TONTINE_WRITE')
  const navigate = useNavigate()

  const [list, setList] = useState<Tontine[] | null>(null)
  const [filter, setFilter] = useState<TontineStatus | ''>('')
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)
  const [reload, setReload] = useState(0)

  const [form, setForm] = useState<{ tontine: Tontine | null } | null>(null)
  const [statusFor, setStatusFor] = useState<Tontine | null>(null)
  const [deleting, setDeleting] = useState<Tontine | null>(null)
  const [deleteError, setDeleteError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [details, setDetails] = useState<Tontine | null>(null)

  useEffect(() => {
    let cancelled = false
    api<Tontine[]>('/v1/tontines', {}, session?.token)
      .then((l) => { if (!cancelled) { setList(l); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [reload, session?.token])

  const refresh = useCallback(() => setReload((n) => n + 1), [])

  const count = (s: TontineStatus) => list?.filter((t) => t.status === s).length ?? 0
  const shown = (list ?? [])
    .filter((t) => !filter || t.status === filter)
    .sort((a, b) => ORDER.indexOf(a.status) - ORDER.indexOf(b.status))

  async function confirmDelete() {
    if (!deleting) return
    setBusy(true)
    setDeleteError(null)
    try {
      await api<void>(`/v1/tontines/${deleting.id}`, { method: 'DELETE' }, session?.token)
      setFlash(`Tontine « ${deleting.name} » ${t('tontine.list.deleted')}`)
      setDeleting(null)
      refresh()
    } catch (err) {
      setDeleteError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  const chip = (s: TontineStatus | '', label: string, n?: number) => (
    <button key={s || 'all'} className={`btn btn-sm ${filter === s ? 'btn-primary' : 'btn-outline-secondary'}`} onClick={() => setFilter(s)}>
      {label}{n !== undefined && <span className="ms-1 opacity-75">({n})</span>}
    </button>
  )

  return (
    <div className="d-flex flex-column gap-3">
      {flash && (
        <div className="alert alert-success d-flex justify-content-between align-items-center py-2 mb-0" role="status">
          <span>{flash}</span>
          <button className="btn-close" aria-label={t('ui.close')} onClick={() => setFlash(null)} />
        </div>
      )}

      <div className="card border-0 shadow-sm">
        <div className="card-header bg-transparent d-flex flex-wrap gap-2 justify-content-between align-items-center">
          <div className="d-flex flex-wrap gap-2">
            {chip('', t('tontine.list.all'), list?.length)}
            {ORDER.map((s) => chip(s, t(statusKey[s]), count(s)))}
          </div>
          {canWrite && (
            <button className="btn btn-primary btn-sm" onClick={() => setForm({ tontine: null })}>
              <i className="bi bi-plus-lg me-1" />{t('tontine.list.new')}
            </button>
          )}
        </div>

        {error && <div role="alert" className="alert alert-danger m-3 mb-0">{error}</div>}

        <div className="table-responsive">
          <table className="table table-hover align-middle mb-0">
            <thead className="table-light">
              <tr>
                <th>{t('nav.tontines')}</th>
                <th className="d-none d-md-table-cell">{t('tontine.list.contribution')}</th>
                <th className="d-none d-lg-table-cell">{t('tontine.list.start')}</th>
                <th className="text-center">{t('tontine.list.participants')}</th>
                <th>{t('tontine.list.status')}</th>
                <th className="text-end">{t('tontine.list.actions')}</th>
              </tr>
            </thead>
            <tbody>
              {shown.map((tontine) => (
                <tr key={tontine.id}>
                  <td>
                    <button className="btn btn-link p-0 fw-medium text-start text-decoration-none" onClick={() => setDetails(tontine)}>{tontine.name}</button>
                    <div className="small text-body-secondary">{t(typeKey[tontine.type])} · {t(frequencyKey[tontine.frequency])}</div>
                  </td>
                  <td className="d-none d-md-table-cell">{tontine.contributionAmountXof === null ? <span className="text-body-secondary">{t('tontine.list.variable')}</span> : fcfa(tontine.contributionAmountXof)}</td>
                  <td className="d-none d-lg-table-cell">{new Date(tontine.startDate).toLocaleDateString(locale)}</td>
                  <td className="text-center">{tontine.participants}</td>
                  <td><span className={`badge text-bg-${STATUS_BADGE[tontine.status]}`}>{t(statusKey[tontine.status])}</span></td>
                  <td className="text-end text-nowrap">
                    <button className="btn btn-sm btn-light me-1" title={t('tontine.list.details')} aria-label={`${t('tontine.list.details')} ${tontine.name}`} onClick={() => setDetails(tontine)}>
                      <i className="bi bi-eye" />
                    </button>
                    <button className="btn btn-sm btn-light me-1" title={t('tontine.list.participantsTours')} aria-label={`${t('tontine.list.participantsTours')} ${tontine.name}`} onClick={() => navigate(`/tontines/${tontine.id}`)}>
                      <i className="bi bi-people" />
                    </button>
                    {canWrite && tontine.status !== 'CLOSED' && (
                      <button className="btn btn-sm btn-light me-1" title={t('tontine.list.edit')} aria-label={`${t('tontine.list.edit')} ${tontine.name}`} onClick={() => setForm({ tontine })}>
                        <i className="bi bi-pencil" />
                      </button>
                    )}
                    {canWrite && tontine.nextStatuses.length > 0 && (
                      <button className="btn btn-sm btn-light me-1" title={t('tontine.list.changeStatus')} aria-label={`${t('tontine.list.changeStatus')} ${tontine.name}`} onClick={() => setStatusFor(tontine)}>
                        <i className="bi bi-toggles" />
                      </button>
                    )}
                    {canWrite && tontine.deletable && (
                      <button className="btn btn-sm btn-light text-danger" title={t('tontine.list.delete')} aria-label={`${t('tontine.list.delete')} ${tontine.name}`} onClick={() => { setDeleteError(null); setDeleting(tontine) }}>
                        <i className="bi bi-trash" />
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {list && shown.length === 0 && (
                <tr>
                  <td colSpan={6} className="text-center text-body-secondary py-5">
                    {filter ? t('tontine.list.noWithStatus') : t('tontine.list.empty')}
                    {!filter && canWrite && <div className="mt-2"><button className="btn btn-primary btn-sm" onClick={() => setForm({ tontine: null })}>{t('tontine.list.createFirst')}</button></div>}
                  </td>
                </tr>
              )}
              {!list && !error && <tr><td colSpan={6} className="text-center text-body-secondary py-5">{t('tontine.list.loading')}</td></tr>}
            </tbody>
          </table>
        </div>
        <div className="card-footer bg-transparent small text-body-secondary">
          {t('tontine.list.deleteNote')}
        </div>
      </div>

      {form && (
        <TontineFormModal
          tontine={form.tontine}
          onClose={() => setForm(null)}
          onSaved={(savedTontine, created) => {
            setForm(null)
            setFlash(`Tontine « ${savedTontine.name} » ${created ? t('tontine.list.created') : t('tontine.list.updated')}`)
            refresh()
          }}
        />
      )}
      {statusFor && (
        <TontineStatusModal
          tontine={statusFor}
          onClose={() => setStatusFor(null)}
          onSaved={(savedTontine) => { setStatusFor(null); setFlash(`« ${savedTontine.name} » : ${t('tontine.list.statusChanged')} « ${t(statusKey[savedTontine.status])} ».`); refresh() }}
        />
      )}
      {deleting && (
        <Modal
          size="md"
          title={t('tontine.list.deleteTitle')}
          onClose={() => setDeleting(null)}
          footer={
            <>
              <button className="btn btn-light" onClick={() => setDeleting(null)}>{t('ui.cancel')}</button>
              <button className="btn btn-danger" disabled={busy} onClick={confirmDelete}>{busy ? t('ui.saving') : t('tontine.list.deleteForever')}</button>
            </>
          }
        >
          {deleteError && <div role="alert" className="alert alert-danger py-2">{deleteError}</div>}
          <p className="mb-0">
            « <strong>{deleting.name}</strong> » {t('tontine.list.deleteIntro')} ({deleting.participants}). {t('tontine.list.irreversible')}
          </p>
        </Modal>
      )}
      {details && (
        <Modal
          size="md"
          title={details.name}
          onClose={() => setDetails(null)}
          footer={<button className="btn btn-light" onClick={() => setDetails(null)}>{t('ui.close')}</button>}
        >
          <dl className="row mb-0">
            <dt className="col-5">{t('tontine.list.status')}</dt><dd className="col-7"><span className={`badge text-bg-${STATUS_BADGE[details.status]}`}>{t(statusKey[details.status])}</span></dd>
            <dt className="col-5">{t('tontine.list.type')}</dt><dd className="col-7">{t(typeKey[details.type])}</dd>
            <dt className="col-5">{t('tontine.list.frequency')}</dt><dd className="col-7">{t(frequencyKey[details.frequency])}</dd>
            <dt className="col-5">{t('tontine.list.contribution')}</dt><dd className="col-7">{details.contributionAmountXof === null ? t('tontine.list.variable') : fcfa(details.contributionAmountXof)}</dd>
            <dt className="col-5">{t('tontine.list.period')}</dt>
            <dd className="col-7">
              {new Date(details.startDate).toLocaleDateString(locale)}
              {details.endDate && ` → ${new Date(details.endDate).toLocaleDateString(locale)}`}
            </dd>
            <dt className="col-5">{t('tontine.list.participants')}</dt><dd className="col-7">{details.participants}</dd>
            <dt className="col-5">{t('installments.title')}</dt><dd className="col-7">{details.installments}</dd>
            <dt className="col-5">{t('tontine.list.beneficiaries')}</dt><dd className="col-7">{details.rotationMode === 'AUTO' ? t('tontine.list.automaticOrder') : t('tontine.list.manualOrder')}</dd>
            <dt className="col-5">{t('tontine.list.penalty')}</dt><dd className="col-7">{translatedPenalty(details.penaltyRule, t, locale)}</dd>
            {details.description && (<><dt className="col-5">{t('tontine.list.description')}</dt><dd className="col-7">{details.description}</dd></>)}
            {details.rules && (<><dt className="col-5">{t('tontine.list.rules')}</dt><dd className="col-7" style={{ whiteSpace: 'pre-wrap' }}>{details.rules}</dd></>)}
          </dl>
        </Modal>
      )}
    </div>
  )
}
