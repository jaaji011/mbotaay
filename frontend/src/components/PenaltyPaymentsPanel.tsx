import { useEffect, useState } from 'react'
import ConfirmModal from './ConfirmModal'
import ReasonModal from './ReasonModal'
import { api, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'

type Pay = { id: string; penaltyId: string; amountXof: number; method: 'CASH'|'WAVE'|'ORANGE_MONEY'|'FREE_MONEY'; status: 'PENDING_VERIFICATION'|'CONFIRMED'|'REVERSED'|'FAILED'; providerRef: string|null; receiptNumber: string|null; paidAt: string }
const methodKeys: Record<Pay['method'], TranslationKey> = { CASH: 'payment.method.cash', WAVE: 'payment.method.wave', ORANGE_MONEY: 'payment.method.orange', FREE_MONEY: 'payment.method.free' }

export default function PenaltyPaymentsPanel({ penaltyId, amountXof, onChange }: { penaltyId: string; amountXof: number; onChange: () => void }) {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const money = (amount: number) => `${new Intl.NumberFormat(locale).format(amount)} FCFA`
  const [items, setItems] = useState<Pay[] | null>(null)
  const [amount, setAmount] = useState('')
  const [method, setMethod] = useState<Pay['method']>('CASH')
  const [ref, setRef] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirm, setConfirm] = useState<Pay | null>(null)
  const [reverse, setReverse] = useState<Pay | null>(null)
  const [reload, setReload] = useState(0)
  const canConfirm = hasPermission(session,'PAYMENT_CONFIRM')
  const canReverse = hasPermission(session,'PAYMENT_REVERSE')
  const canRecord = hasPermission(session,'PENALTY_MANAGE')
  useEffect(() => { api<Pay[]>(`/v1/penalties/${penaltyId}/payments`, {}, session?.token).then(setItems).catch(e => setError(e.message)) }, [penaltyId, reload, session?.token])
  const collected = (items ?? []).filter(p => p.status === 'CONFIRMED').reduce((n,p) => n+p.amountXof,0)
  const awaiting = (items ?? []).filter(p => p.status === 'PENDING_VERIFICATION').reduce((n,p) => n+p.amountXof,0)
  const remaining = Math.max(0, amountXof-collected-awaiting)
  async function post(path: string, body?: unknown) {
    setBusy(true); setError('')
    try { await api(`/v1/penalties${path}`, { method:'POST', body: body === undefined ? undefined : JSON.stringify(body) }, session?.token); setReload(n=>n+1); onChange() }
    catch(e) { setError(e instanceof Error ? e.message : t('penaltyPayments.error')); throw e }
    finally { setBusy(false) }
  }
  return <div className="p-3 bg-body-tertiary border-top">
    {error && <div className="alert alert-danger py-1">{error}</div>}
    <div className="small mb-2">{t('penaltyPayments.collected')} <strong>{money(collected)}</strong> · {t('penaltyPayments.awaiting')} <strong>{money(awaiting)}</strong> · {t('penaltyPayments.remaining')} <strong>{money(remaining)}</strong></div>
    {remaining > 0 && canRecord && <form className="row g-2 mb-3" onSubmit={async e => { e.preventDefault(); try { await post(`/${penaltyId}/payments`, { amountXof:Number(amount), method, providerRef:ref || null }); setAmount(''); setRef('') } catch { /* message displayed above */ } }}>
      <div className="col-sm-3"><input className="form-control form-control-sm" type="number" min="1" max={remaining} required value={amount} onChange={e=>setAmount(e.target.value)} placeholder={t('penaltyPayments.amountPlaceholder')} aria-label={t('penaltyPayments.amountLabel')} /></div>
      <div className="col-sm-3"><select className="form-select form-select-sm" value={method} onChange={e=>setMethod(e.target.value as Pay['method'])}>{Object.keys(methodKeys).map(k=><option key={k} value={k}>{t(methodKeys[k as Pay['method']])}</option>)}</select></div>
      {method !== 'CASH' && <div className="col-sm-3"><input className="form-control form-control-sm" required value={ref} onChange={e=>setRef(e.target.value)} placeholder={t('penaltyPayments.operatorReference')} aria-label={t('penaltyPayments.operatorReference')} /></div>}
      <div className="col-sm-3"><button className="btn btn-sm btn-primary" disabled={busy}>{t('penaltyPayments.record')}</button></div>
    </form>}
    {items?.length ? <div className="table-responsive"><table className="table table-sm mb-0"><thead><tr><th>{t('penaltyPayments.date')}</th><th>{t('penaltyPayments.amount')}</th><th>{t('penaltyPayments.method')}</th><th>{t('penaltyPayments.receiptStatus')}</th><th /></tr></thead><tbody>{items.map(p=><tr key={p.id}><td>{new Date(p.paidAt).toLocaleString(locale)}</td><td>{money(p.amountXof)}</td><td>{t(methodKeys[p.method])}</td><td>{p.status === 'CONFIRMED' ? `${t('penaltyPayments.confirmed')} · ${p.receiptNumber}` : p.status === 'PENDING_VERIFICATION' ? `${t('penaltyPayments.toReconcile')} · ${p.providerRef}` : p.status === 'REVERSED' ? t('penaltyPayments.reversed') : t('penaltyPayments.failed')}</td><td className="text-end text-nowrap">{p.status==='PENDING_VERIFICATION' && canConfirm && <button className="btn btn-sm btn-outline-success me-1" onClick={()=>setConfirm(p)}>{t('penaltyPayments.confirm')}</button>}{p.status==='CONFIRMED' && canReverse && <button className="btn btn-sm btn-outline-danger" onClick={()=>setReverse(p)}>{t('penaltyPayments.reverse')}</button>}</td></tr>)}</tbody></table></div> : <div className="small text-body-secondary">{t('penaltyPayments.none')}</div>}
    {confirm && <ConfirmModal title={t('penaltyPayments.confirmTitle')} text={`${t('penaltyPayments.verifyBefore')} ${money(confirm.amountXof)} (${confirm.providerRef}).`} confirmLabel={t('penaltyPayments.confirmAfter')} onClose={()=>setConfirm(null)} onConfirm={async()=>{ await post(`/payments/${confirm.id}/confirm`, { providerRef:confirm.providerRef }); setConfirm(null) }} />}
    {reverse && <ReasonModal title={t('penaltyPayments.reverseTitle')} intro={`${t('penaltyPayments.reverseIntroBefore')} ${reverse.receiptNumber} (${money(reverse.amountXof)}) ${t('penaltyPayments.reverseIntroAfter')}`} confirmLabel={t('penaltyPayments.reverse')} danger onClose={()=>setReverse(null)} onConfirm={async reason=>{ await post(`/payments/${reverse.id}/reverse`, {reason}); setReverse(null) }} />}
  </div>
}
