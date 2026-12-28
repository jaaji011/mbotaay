import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react'
import { api, fcfa } from '../lib/api'
import { useAuth } from '../lib/auth'
import type { Tontine } from '../lib/tontines'
import type { Rotation } from '../lib/payouts'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import MonthlyContributionSimulation from './MonthlyContributionSimulation'

interface Installment { id: string; memberId: string; cycleNo: number; dueDate: string; amountDueXof: number; amountPaidXof: number; status: 'PENDING'|'PARTIAL'|'PAID'|'CANCELLED' }
interface Props { tontine: Tontine; canWrite: boolean; onChanged: (message: string) => void }
const STATUS: Record<Installment['status'], {label:TranslationKey;badge:string}> = {
  PENDING:{label:'installments.status.pending',badge:'warning'}, PARTIAL:{label:'installments.status.partial',badge:'info'}, PAID:{label:'installments.status.paid',badge:'success'}, CANCELLED:{label:'installments.status.cancelled',badge:'secondary'},
}

export default function InstallmentsPanel({ tontine, canWrite, onChanged }: Props) {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const [items, setItems] = useState<Installment[]>([])
  const [rotation, setRotation] = useState<Rotation|null>(null)
  const [cycles, setCycles] = useState('1')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const reload = useCallback(() => {
    setLoading(true)
    Promise.all([
      api<Installment[]>(`/v1/tontines/${tontine.id}/installments`, {}, session?.token),
      api<Rotation>(`/v1/tontines/${tontine.id}/rotation`, {}, session?.token),
    ]).then(([list, r]) => { setItems(list); setRotation(r); setError('') })
      .catch((e: Error) => setError(e.message)).finally(() => setLoading(false))
  }, [tontine.id, session?.token])

  useEffect(() => { reload() }, [reload])
  const members = useMemo(() => new Map(rotation?.participants.map(p => [p.memberId, `${p.memberNumber} · ${p.fullName}`]) ?? []), [rotation])
  const canGenerate = canWrite && tontine.status !== 'CLOSED' && tontine.status !== 'SUSPENDED'
    && tontine.frequency !== 'FREE' && tontine.contributionAmountXof !== null && tontine.participants > 0

  async function generate(e: FormEvent) {
    e.preventDefault(); setBusy(true); setError('')
    try {
      const created = await api<Installment[]>(`/v1/tontines/${tontine.id}/installments/generate`, {
        method: 'POST', body: JSON.stringify({ cycles: Number(cycles) }),
      }, session?.token)
      await reload()
      onChanged(`${created.length} ${t('installments.created')}`)
    } catch (e) { setError(e instanceof Error ? e.message : t('installments.generationFailed')) }
    finally { setBusy(false) }
  }

  return <div>
    <MonthlyContributionSimulation tontine={tontine} />
    {error && <div className="alert alert-danger py-2" role="alert">{error}</div>}
    <div className="d-flex flex-wrap justify-content-between align-items-end gap-3 mb-3">
      <div><h3 className="h6 mb-1">{t('installments.title')}</h3><p className="small text-body-secondary mb-0">{t('installments.description')}</p></div>
      {canGenerate && <form className="d-flex align-items-end gap-2" onSubmit={generate}>
        <div><label className="form-label small mb-1" htmlFor="installment-cycles">{t('installments.cycles')}</label><input id="installment-cycles" className="form-control form-control-sm" type="number" min="1" max="120" required value={cycles} onChange={e=>setCycles(e.target.value)} style={{width:100}}/></div>
        <button className="btn btn-primary btn-sm" disabled={busy || !Number(cycles) || Number(cycles)>120}>{busy?t('installments.generating'):t('installments.generate')}</button>
      </form>}
    </div>
    {!canGenerate && canWrite && <div className="alert alert-info py-2 small">{t('installments.requirements')}</div>}
    {loading ? <p className="text-body-secondary">{t('installments.loading')}</p> : <>
      <div className="small text-body-secondary mb-2">{items.length} {t('tontine.installments')} · {tontine.participants} {t('installments.activeParticipants')}</div>
      <div className="table-responsive"><table className="table table-sm align-middle"><thead className="table-light"><tr><th>{t('installments.cycle')}</th><th>{t('installments.dueDate')}</th><th>{t('installments.member')}</th><th>{t('installments.status')}</th><th className="text-end">{t('installments.paid')}</th><th className="text-end">{t('installments.remaining')}</th></tr></thead><tbody>
        {items.map(i=><tr key={i.id}><td>{i.cycleNo}</td><td>{new Date(`${i.dueDate}T12:00:00`).toLocaleDateString(language === 'wo' ? 'wo-SN' : 'fr-FR')}</td><td>{members.get(i.memberId) ?? t('installments.memberFallback')}</td><td><span className={`badge text-bg-${STATUS[i.status].badge}`}>{t(STATUS[i.status].label)}</span></td><td className="text-end">{fcfa(i.amountPaidXof)}</td><td className="text-end">{fcfa(Math.max(0,i.amountDueXof-i.amountPaidXof))}</td></tr>)}
        {!items.length && <tr><td colSpan={6} className="text-center text-body-secondary py-4">{t('installments.empty')}</td></tr>}
      </tbody></table></div>
    </>}
  </div>
}
