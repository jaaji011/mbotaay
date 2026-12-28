import { useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import {
  emptyInput, toInput, toPayload,
  type Frequency, type PenaltyRule, type Tontine, type TontineInput, type TontineType,
} from '../lib/tontines'
import Modal from './Modal'
import { useLanguage, type TranslationKey } from '../lib/i18n'

const typeKey: Record<TontineType, TranslationKey> = {
  ROTATIVE:'tontine.type.rotative', DAILY:'tontine.type.daily', WEEKLY:'tontine.type.weekly', MONTHLY:'tontine.type.monthly', SAVINGS:'tontine.type.savings',
  FIXED:'tontine.type.fixed', VARIABLE:'tontine.type.variable', SPECIAL:'tontine.type.special', MIXED:'tontine.type.mixed',
}
const frequencyKey: Record<Frequency, TranslationKey> = {
  DAILY:'tontine.frequency.daily', WEEKLY:'tontine.frequency.weekly', MONTHLY:'tontine.frequency.monthly', YEARLY:'tontine.frequency.yearly', FREE:'tontine.frequency.free',
}
const periodKey: Record<PenaltyRule['period'], TranslationKey> = {
  ONCE:'tontine.form.once', DAILY:'tontine.form.dailyPeriod', WEEKLY:'tontine.form.weeklyPeriod',
}

interface Props {
  tontine: Tontine | null // null = création
  onClose: () => void
  onSaved: (t: Tontine, created: boolean) => void
}

export default function TontineFormModal({ tontine, onClose, onSaved }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [f, setF] = useState<TontineInput>(tontine ? toInput(tontine) : { ...emptyInput, startDate: new Date().toISOString().slice(0, 10) })
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const locked = tontine?.structureLocked ?? false
  const set = <K extends keyof TontineInput>(k: K, v: TontineInput[K]) => setF({ ...f, [k]: v })
  const text = (k: keyof TontineInput) => (e: { target: { value: string } }) => set(k, e.target.value as never)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    const payload = toPayload(f)
    if ('error' in payload) return setError(payload.error)
    setBusy(true)
    try {
      const saved = await api<Tontine>(
        tontine ? `/v1/tontines/${tontine.id}` : '/v1/tontines',
        { method: tontine ? 'PUT' : 'POST', body: JSON.stringify(payload.body) },
        session?.token,
      )
      onSaved(saved, !tontine)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal
      title={tontine ? `${t('tontine.form.edit')} « ${tontine.name} »` : t('tontine.form.create')}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="tontine-form" className="btn btn-primary" disabled={busy}>
            {busy ? t('ui.saving') : t('tontine.form.save')}
          </button>
        </>
      }
    >
      <form id="tontine-form" onSubmit={submit} className="row g-3">
        {error && <div role="alert" className="alert alert-danger py-2 mb-0">{error}</div>}
        {locked && (
          <div className="alert alert-info py-2 mb-0" role="note">
            <i className="bi bi-lock me-1" />
            {t('tontine.form.locked')}
          </div>
        )}
        <div className="col-12">
          <label className="form-label" htmlFor="t-name">{t('tontine.form.name')} *</label>
          <input id="t-name" className="form-control" value={f.name} onChange={text('name')} maxLength={150} required autoFocus />
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="t-type">{t('tontine.list.type')} *</label>
          <select id="t-type" className="form-select" value={f.type} disabled={locked} onChange={(e) => set('type', e.target.value as TontineType)}>
            {Object.keys(typeKey).map((k) => <option key={k} value={k}>{t(typeKey[k as TontineType])}</option>)}
          </select>
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="t-freq">{t('tontine.form.frequency')} *</label>
          <select id="t-freq" className="form-select" value={f.frequency} disabled={locked} onChange={(e) => set('frequency', e.target.value as Frequency)}>
            {Object.keys(frequencyKey).map((k) => <option key={k} value={k}>{t(frequencyKey[k as Frequency])}</option>)}
          </select>
        </div>
        <div className="col-md-4">
          <label className="form-label" htmlFor="t-amount">{t('tontine.form.amount')}</label>
          <input id="t-amount" className="form-control" inputMode="numeric" value={f.amount} disabled={locked} onChange={text('amount')} placeholder="10000" />
          <div className="form-text">{t('tontine.form.amountEmpty')}</div>
        </div>
        <div className="col-md-4">
          <label className="form-label" htmlFor="t-start">{t('tontine.form.start')} *</label>
          <input id="t-start" type="date" className="form-control" value={f.startDate} disabled={locked} onChange={text('startDate')} required />
        </div>
        <div className="col-md-4">
          <label className="form-label" htmlFor="t-end">{t('tontine.form.end')}</label>
          <input id="t-end" type="date" className="form-control" value={f.endDate} onChange={text('endDate')} />
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="t-rot">{t('tontine.form.rotation')}</label>
          <select id="t-rot" className="form-select" value={f.rotationMode} onChange={text('rotationMode')}>
            <option value="MANUAL">{t('tontine.form.manual')}</option>
            <option value="AUTO">{t('tontine.form.automatic')}</option>
          </select>
        </div>
        <div className="col-12">
          <label className="form-label" htmlFor="t-desc">{t('tontine.form.description')}</label>
          <textarea id="t-desc" className="form-control" rows={2} value={f.description} onChange={text('description')} maxLength={1000} />
        </div>

        <div className="col-12">
          <div className="form-check form-switch">
            <input id="t-pen" className="form-check-input" type="checkbox" role="switch" checked={f.penaltyOn} onChange={(e) => set('penaltyOn', e.target.checked)} />
            <label className="form-check-label" htmlFor="t-pen">{t('tontine.form.penalty')}</label>
          </div>
        </div>
        {f.penaltyOn && (
          <>
            <div className="col-md-3">
              <label className="form-label" htmlFor="p-type">{t('tontine.form.calculation')}</label>
              <select id="p-type" className="form-select" value={f.penaltyType} onChange={(e) => set('penaltyType', e.target.value as 'FIXED' | 'PERCENT')}>
                <option value="FIXED">{t('tontine.form.fixed')}</option>
                <option value="PERCENT">{t('tontine.form.percent')}</option>
              </select>
            </div>
            <div className="col-md-3">
              <label className="form-label" htmlFor="p-val">{f.penaltyType === 'FIXED' ? t('tontine.form.amountFCFA') : t('tontine.form.percentLabel')}</label>
              <input id="p-val" className="form-control" inputMode="decimal" value={f.penaltyValue} onChange={text('penaltyValue')} />
            </div>
            <div className="col-md-6">
              <label className="form-label" htmlFor="p-per">{t('tontine.form.apply')}</label>
              <select id="p-per" className="form-select" value={f.penaltyPeriod} onChange={(e) => set('penaltyPeriod', e.target.value as PenaltyRule['period'])}>
                {Object.keys(periodKey).map((k) => <option key={k} value={k}>{t(periodKey[k as PenaltyRule['period']])}</option>)}
              </select>
            </div>
            <div className="col-md-6">
              <label className="form-label" htmlFor="p-grace">{t('tontine.form.grace')}</label>
              <input id="p-grace" className="form-control" inputMode="numeric" value={f.penaltyGrace} onChange={text('penaltyGrace')} />
            </div>
            <div className="col-md-6">
              <label className="form-label" htmlFor="p-max">{t('tontine.form.cap')}</label>
              <input id="p-max" className="form-control" inputMode="numeric" value={f.penaltyMax} onChange={text('penaltyMax')} />
            </div>
          </>
        )}

        <div className="col-12">
          <label className="form-label" htmlFor="t-rules">{t('tontine.form.rules')}</label>
          <textarea id="t-rules" className="form-control" rows={3} value={f.rules} onChange={text('rules')} maxLength={4000} />
        </div>
      </form>
    </Modal>
  )
}
