import { useEffect, useState } from 'react'
import { api, downloadApiFile } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import PushNotificationControl from '../components/PushNotificationControl'

interface MyInstallment {
  id: string
  tontineId: string
  tontineName: string
  cycleNo: number
  dueDate: string
  amountDueXof: number
  amountPaidXof: number
  remainingXof: number
  status: 'PENDING' | 'PARTIAL' | 'PAID' | 'CANCELLED'
  overdue: boolean
}
interface MyPayment {
  id: string
  tontineId: string
  tontineName: string
  cycles: number[]
  /** part reportée sur les échéances suivantes (avance) */
  advanceXof: number
  unappliedCreditXof: number
  amountXof: number
  method: 'CASH' | 'WAVE' | 'ORANGE_MONEY' | 'FREE_MONEY'
  status: 'PENDING_VERIFICATION' | 'CONFIRMED' | 'REVERSED' | 'FAILED'
  receiptNumber: string | null
  paidAt: string
}
interface CommunityContribution {
  id: string
  paidAt: string
  memberName: string
  memberNumber: string
  tontineName: string
  cycleNo: number | null
  amountXof: number
  method: MyPayment['method']
  status: MyPayment['status']
  receiptNumber: string | null
}
interface CommunityContributionPage {
  linked: boolean
  content: CommunityContribution[]
  totalElements: number
  page: number
  size: number
  totalPages: number
}
interface CommunityInstallment {
  memberName: string; memberNumber: string; tontineName: string; cycleNo: number; dueDate: string
  amountDueXof: number; amountPaidXof: number; status: MyInstallment['status']
}
interface CommunityInstallmentPage { content: CommunityInstallment[]; totalElements: number; page: number; totalPages: number }
interface MyPayout {
  id: string
  tontineName: string
  cycleNo: number
  status: 'PLANNED' | 'PAID'
  amountXof: number
  paidAt: string | null
}
const METHOD_KEY: Record<MyPayment['method'], TranslationKey> = {
  CASH: 'payment.method.cash', WAVE: 'payment.method.wave', ORANGE_MONEY: 'payment.method.orange', FREE_MONEY: 'payment.method.free',
}
const PAY_STATUS: Record<MyPayment['status'], { key: TranslationKey; badge: string }> = {
  CONFIRMED: { key: 'mySpace.paymentStatus.confirmed', badge: 'success' },
  PENDING_VERIFICATION: { key: 'mySpace.paymentStatus.pending', badge: 'warning' },
  REVERSED: { key: 'mySpace.paymentStatus.reversed', badge: 'dark' },
  FAILED: { key: 'mySpace.paymentStatus.failed', badge: 'danger' },
}
interface MyPenalty {
  id: string
  tontineName: string
  cycleNo: number
  lateDays: number
  amountXof: number
  paidXof:number
  waivedXof:number
  remainingXof:number
  validatedAt: string | null
}
interface Notification {id:string;title:string;message:string;createdAt:string}
interface NotificationPreferences {smsOptIn:boolean;whatsappOptIn:boolean}
interface MySpaceData {
  linked: boolean
  fullName: string | null
  memberNumber: string | null
  totalDueXof: number
  totalPaidXof: number
  totalOverdueXof: number
  installments: MyInstallment[]
  payments: MyPayment[]
  payouts: MyPayout[]
  penalties?: MyPenalty[]
  totalPenaltiesXof?: number
  notifications?:Notification[]
}

const STATUS: Record<MyInstallment['status'], { key: TranslationKey; badge: string }> = {
  PENDING: { key: 'mySpace.installmentStatus.pending', badge: 'secondary' },
  PARTIAL: { key: 'mySpace.installmentStatus.partial', badge: 'warning' },
  PAID: { key: 'mySpace.installmentStatus.paid', badge: 'success' },
  CANCELLED: { key: 'mySpace.installmentStatus.cancelled', badge: 'dark' },
}

/** Espace d'un membre : ses propres cotisations, en lecture seule. */
export default function MySpace() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const money = (amount: number) => `${new Intl.NumberFormat(locale).format(amount)} FCFA`
  // Le calendrier des échéances suit le fuseau de Dakar, comme le serveur.
  const currentMonth = new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Dakar', year: 'numeric', month: '2-digit' }).formatToParts(new Date())
  const monthKey = `${currentMonth.find(p => p.type === 'year')?.value}-${currentMonth.find(p => p.type === 'month')?.value}`
  const [data, setData] = useState<MySpaceData | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [tab, setTab] = useState<'due' | 'pay' | 'tours' | 'pen' | 'community' | 'month'>('due')
  const [monthPage, setMonthPage] = useState(0)
  const [monthData, setMonthData] = useState<CommunityInstallmentPage | null>(null)
  const [monthBusy, setMonthBusy] = useState(false)
  const [monthError, setMonthError] = useState('')
  const [communityPage, setCommunityPage] = useState(0)
  const [communityData, setCommunityData] = useState<CommunityContributionPage | null>(null)
  const [communityBusy, setCommunityBusy] = useState(false)
  const [communityError, setCommunityError] = useState<string | null>(null)
  const[notifications,setNotifications]=useState<Notification[]>([])
  const [attestationTontineId,setAttestationTontineId]=useState('')
  const [attestationBusy,setAttestationBusy]=useState(false)
  const [notificationPreferences,setNotificationPreferences]=useState<NotificationPreferences|null>(null)
  const [preferenceDraft,setPreferenceDraft]=useState<NotificationPreferences|null>(null)
  const [savingPreferences,setSavingPreferences]=useState(false)
  const [preferencesSaved,setPreferencesSaved]=useState(false)
  const [preferencesUnavailable,setPreferencesUnavailable]=useState(false)

  useEffect(() => {
    let cancelled = false
    api<MySpaceData>('/v1/me/space', {}, session?.token)
      .then((d) => { if (!cancelled) setData(d) })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    api<NotificationPreferences>('/v1/me/notification-preferences',{},session?.token)
      .then(p=>{if(!cancelled){setNotificationPreferences(p);setPreferenceDraft(p)}})
      .catch(()=>{if(!cancelled)setPreferencesUnavailable(true)})
    api<Notification[]>('/v1/me/notifications',{},session?.token).then(n=>{if(!cancelled)setNotifications(n)}).catch(()=>undefined)
    return () => { cancelled = true }
  }, [session?.token])

  useEffect(() => {
    if (tab !== 'month') return
    let cancelled = false
    setMonthBusy(true); setMonthError(''); setMonthData(null)
    const refresh = () => api<CommunityInstallmentPage>(`/v1/me/community-installments?page=${monthPage}&size=25`, {}, session?.token)
      .then(result => { if (!cancelled) setMonthData(result) })
      .catch((e: Error) => { if (!cancelled) setMonthError(e.message) })
      .finally(() => { if (!cancelled) setMonthBusy(false) })
    void refresh()
    const onFocus = () => { void refresh() }
    const timer = window.setInterval(() => { if (document.visibilityState === 'visible') void refresh() }, 30000)
    window.addEventListener('focus', onFocus)
    return () => { cancelled = true; window.clearInterval(timer); window.removeEventListener('focus', onFocus) }
  }, [tab, monthPage, session?.token])

  useEffect(() => {
    if (tab !== 'community') return
    let cancelled = false
    setCommunityBusy(true)
    setCommunityError(null)
    api<CommunityContributionPage>(`/v1/me/community-contributions?page=${communityPage}&size=25`, {}, session?.token)
      .then((page) => { if (!cancelled) setCommunityData(page) })
      .catch((e: Error) => { if (!cancelled) setCommunityError(e.message) })
      .finally(() => { if (!cancelled) setCommunityBusy(false) })
    return () => { cancelled = true }
  }, [tab, communityPage, session?.token])

  if (error) return <div role="alert" className="alert alert-danger">{error}</div>
  if (!data) return <p className="text-body-secondary">{t('mySpace.loading')}</p>
  if (!data.linked) return <div className="alert alert-info">{t('mySpace.notLinked')}</div>
  const currentInstallments = data.installments.filter(i => i.dueDate.slice(0, 7) === monthKey)

  const attestationOptions = Array.from(new Map([
    ...data.installments.map(i=>[i.tontineId,i.tontineName] as const),
    ...data.payments.map(p=>[p.tontineId,p.tontineName] as const),
  ]).entries())
  async function downloadAttestation(){if(!attestationTontineId)return;setAttestationBusy(true);setError(null);try{await downloadApiFile(`/v1/me/attestation.pdf?tontineId=${attestationTontineId}`,'attestation-cotisations.pdf',session?.token)}catch(e){setError(e instanceof Error?e.message:t('mySpace.attestationError'))}finally{setAttestationBusy(false)}}

  async function markNotificationRead(id:string){await api<void>(`/v1/me/notifications/${id}/read`,{method:'POST'},session?.token);setNotifications(items=>items.filter(n=>n.id!==id))}
  async function saveNotificationPreferences(){if(!preferenceDraft)return;setSavingPreferences(true);setError(null);setPreferencesSaved(false);try{const saved=await api<NotificationPreferences>('/v1/me/notification-preferences',{method:'PUT',body:JSON.stringify(preferenceDraft)},session?.token);setNotificationPreferences(saved);setPreferenceDraft(saved);setPreferencesSaved(true)}catch(e){setError(e instanceof Error?e.message:t('mySpace.preferencesError'))}finally{setSavingPreferences(false)}}

  return (
    <div className="d-flex flex-column gap-3">
      {notifications.map(n=><div className="alert alert-info mb-0" role="status" key={n.id}><div className="d-flex justify-content-between gap-3"><div><strong>{n.title}</strong><div>{n.message}</div><div className="small text-body-secondary">{new Date(n.createdAt).toLocaleString(locale)}</div></div><button className="btn btn-sm btn-outline-primary align-self-start" onClick={()=>markNotificationRead(n.id)}>{t('mySpace.readNotification')}</button></div></div>)}
      <div>
        <h2 className="h5 mb-0">{data.fullName}</h2>
        <div className="text-body-secondary small">{t('mySpace.memberNumber')} {data.memberNumber}</div>
      </div>

      <section className="card border-0 shadow-sm"><div className="card-body d-flex flex-wrap align-items-end justify-content-between gap-3">
        <div><h3 className="h6 mb-1">{t('mySpace.attestationTitle')}</h3><p className="small text-body-secondary mb-0">{t('mySpace.attestationIntro')}</p></div>
        <div className="d-flex gap-2 align-items-end"><div><label className="form-label small mb-1" htmlFor="attestation-tontine">{t('mySpace.tontine')}</label><select id="attestation-tontine" className="form-select form-select-sm" value={attestationTontineId||attestationOptions[0]?.[0]||''} onChange={e=>setAttestationTontineId(e.target.value)} disabled={!attestationOptions.length}><option value="">{t('mySpace.noTontine')}</option>{attestationOptions.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></div><button type="button" className="btn btn-sm btn-outline-primary" disabled={!attestationOptions.length||attestationBusy} onClick={()=>void downloadAttestation()}><i className="bi bi-file-earmark-pdf me-1"/>{attestationBusy?t('mySpace.preparing'):t('mySpace.downloadPdf')}</button></div>
      </div></section>

      <PushNotificationControl />

      <section className="card border-0 shadow-sm"><div className="card-body">
        <div className="d-flex flex-wrap justify-content-between align-items-start gap-3"><div><h3 className="h6 mb-1">{t('mySpace.contactPreferences')}</h3><p className="small text-body-secondary mb-2">{t('mySpace.contactIntro')}</p></div><button type="button" className="btn btn-sm btn-outline-primary" disabled={!preferenceDraft||savingPreferences||!notificationPreferences||(preferenceDraft.smsOptIn===notificationPreferences.smsOptIn&&preferenceDraft.whatsappOptIn===notificationPreferences.whatsappOptIn)} onClick={()=>void saveNotificationPreferences()}>{savingPreferences?t('mySpace.saving'):t('mySpace.save')}</button></div>
        {preferencesSaved&&<div className="small text-success mb-2" role="status">{t('mySpace.preferencesSaved')}</div>}
        {!preferenceDraft?<div className="text-body-secondary small">{preferencesUnavailable?t('mySpace.preferencesUnavailable'):t('mySpace.preferencesLoading')}</div>:<div className="d-flex flex-wrap gap-4"><div className="form-check"><input id="pref-sms" className="form-check-input" type="checkbox" checked={preferenceDraft.smsOptIn} disabled={savingPreferences} onChange={e=>{setPreferencesSaved(false);setPreferenceDraft(p=>p?{...p,smsOptIn:e.target.checked}:p)}}/><label className="form-check-label" htmlFor="pref-sms">{t('mySpace.acceptSms')}</label></div><div className="form-check"><input id="pref-whatsapp" className="form-check-input" type="checkbox" checked={preferenceDraft.whatsappOptIn} disabled={savingPreferences} onChange={e=>{setPreferencesSaved(false);setPreferenceDraft(p=>p?{...p,whatsappOptIn:e.target.checked}:p)}}/><label className="form-check-label" htmlFor="pref-whatsapp">{t('mySpace.acceptWhatsapp')}</label></div></div>}
      </div></section>

      <div className="row g-3">
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('mySpace.totalDue')}</div><div className="fs-5 fw-semibold">{money(data.totalDueXof)}</div></div></div></div>
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('mySpace.alreadyPaid')}</div><div className="fs-5 fw-semibold text-success">{money(data.totalPaidXof)}</div></div></div></div>
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('mySpace.overdue')}</div><div className={`fs-5 fw-semibold ${data.totalOverdueXof > 0 ? 'text-danger' : ''}`}>{money(data.totalOverdueXof)}</div></div></div></div>
      </div>

      <ul className="nav nav-tabs" role="tablist">
        {([['due', t('mySpace.installments'), currentInstallments.length], ['pay', t('mySpace.payments'), data.payments.length], ['tours', t('mySpace.payouts'), data.payouts.length], ['pen', t('mySpace.penalties'), (data.penalties ?? []).length], ['month', t('mySpace.communityMonth'), monthData?.totalElements ?? '—'], ['community', t('mySpace.communityPayments'), communityData?.totalElements ?? '—']] as const).map(([k, label, n]) => (
          <li className="nav-item" key={k}>
            <button role="tab" aria-selected={tab === k} className={`nav-link ${tab === k ? 'active' : ''}`} onClick={() => setTab(k)}>
              {label} <span className="badge text-bg-light">{n}</span>
            </button>
          </li>
        ))}
      </ul>

      {tab === 'month' && <section className="card border-0 shadow-sm">
        <div className="card-body border-bottom"><h3 className="h6 mb-1">{t('mySpace.communityMonth')}</h3>
          <p className="small text-body-secondary mb-0">{t('mySpace.communityMonthIntro')}</p></div>
        {monthError && <div className="alert alert-danger mb-0" role="alert">{monthError}</div>}
        <div className="table-responsive"><table className="table align-middle mb-0">
          <thead className="table-light"><tr><th>{t('mySpace.communityMember')}</th><th>{t('mySpace.tontine')}</th><th>{t('mySpace.dueDate')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.paid')}</th><th>{t('mySpace.status')}</th></tr></thead>
          <tbody>{monthData?.content.map((i, index) => <tr key={`${monthPage}-${index}`}>
            <td>{i.memberName}<div className="small text-body-secondary">{i.memberNumber}</div></td><td>{i.tontineName}</td>
            <td>{new Date(`${i.dueDate}T12:00:00Z`).toLocaleDateString(locale, { timeZone: 'UTC' })}</td>
            <td>{money(i.amountDueXof)}</td><td>{money(i.amountPaidXof)}</td>
            <td><span className={`badge text-bg-${STATUS[i.status].badge}`}>{t(STATUS[i.status].key)}</span></td>
          </tr>)}
          {monthBusy && <tr><td colSpan={6}>{t('mySpace.loading')}</td></tr>}
          {!monthBusy && monthData?.content.length === 0 && <tr><td colSpan={6}>{t('mySpace.noInstallments')}</td></tr>}</tbody>
        </table></div>
        {monthData && monthData.totalPages > 1 && <div className="card-body d-flex justify-content-between">
          <button className="btn btn-sm btn-outline-secondary" disabled={monthPage === 0} onClick={() => setMonthPage(p => p - 1)}>{t('mySpace.previous')}</button>
          <span>{monthPage + 1} / {monthData.totalPages}</span>
          <button className="btn btn-sm btn-outline-secondary" disabled={monthPage + 1 >= monthData.totalPages} onClick={() => setMonthPage(p => p + 1)}>{t('mySpace.next')}</button>
        </div>}
      </section>}

      {tab === 'community' && (
        <section className="card border-0 shadow-sm" aria-label={t('mySpace.communityPayments')}>
          <div className="card-body border-bottom">
            <h3 className="h6 mb-1">{t('mySpace.communityPayments')}</h3>
            <p className="small text-body-secondary mb-0">{t('mySpace.communityPaymentsIntro')}</p>
          </div>
          {communityError && <div className="alert alert-danger rounded-0 mb-0" role="alert">{communityError}</div>}
          <div className="table-responsive">
            <table className="table align-middle mb-0">
              <thead className="table-light"><tr><th>{t('mySpace.date')}</th><th>{t('mySpace.communityMember')}</th><th>{t('mySpace.tontine')}</th><th>{t('mySpace.cycle')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.method')}</th><th>{t('mySpace.receipt')}</th><th>{t('mySpace.status')}</th></tr></thead>
              <tbody>
                {communityData?.content.map((p) => (
                  <tr key={p.id}>
                    <td className="text-nowrap">{new Date(p.paidAt).toLocaleDateString(locale)}</td>
                    <td><span className="fw-medium">{p.memberName}</span><div className="small text-body-secondary">{t('mySpace.memberNumber')} {p.memberNumber}</div></td>
                    <td>{p.tontineName}</td><td>{p.cycleNo ?? '—'}</td><td className="text-nowrap">{money(p.amountXof)}</td>
                    <td>{t(METHOD_KEY[p.method])}</td><td className="font-monospace small">{p.receiptNumber ?? '—'}</td>
                    <td><span className={`badge text-bg-${PAY_STATUS[p.status].badge}`}>{t(PAY_STATUS[p.status].key)}</span></td>
                  </tr>
                ))}
                {!communityBusy && communityData?.content.length === 0 && <tr><td colSpan={8} className="text-center text-body-secondary py-4">{t('mySpace.noCommunityPayments')}</td></tr>}
                {communityBusy && <tr><td colSpan={8} className="text-center text-body-secondary py-4">{t('mySpace.loading')}</td></tr>}
              </tbody>
            </table>
          </div>
          {communityData && communityData.totalPages > 1 && <div className="card-body d-flex justify-content-between align-items-center gap-2">
            <span className="small text-body-secondary">{communityPage + 1} / {communityData.totalPages} · {communityData.totalElements}</span>
            <div className="d-flex gap-2"><button className="btn btn-sm btn-outline-secondary" disabled={communityBusy || communityPage <= 0} onClick={() => setCommunityPage((p) => Math.max(0, p - 1))}>{t('mySpace.previous')}</button><button className="btn btn-sm btn-outline-secondary" disabled={communityBusy || communityPage + 1 >= communityData.totalPages} onClick={() => setCommunityPage((p) => p + 1)}>{t('mySpace.next')}</button></div>
          </div>}
        </section>
      )}

      {tab === 'pay' && (
        <div className="card border-0 shadow-sm">
          <div className="table-responsive">
            <table className="table align-middle mb-0" aria-label={t('mySpace.paymentHistory')}>
              <thead className="table-light"><tr><th>{t('mySpace.date')}</th><th>{t('mySpace.tontine')}</th><th>{t('mySpace.cycles')}</th><th>{t('mySpace.method')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.receipt')}</th><th>{t('mySpace.status')}</th><th /></tr></thead>
              <tbody>
                {data.payments.map((p) => (
                  <tr key={p.id} className={p.status === 'REVERSED' ? 'text-body-secondary' : undefined}>
                    <td>{new Date(p.paidAt).toLocaleDateString(locale)}</td>
                    <td className="fw-medium">{p.tontineName}</td>
                    <td>{p.cycles.length ? p.cycles.join(', ') : '—'}{p.advanceXof > 0 && <span className="ms-2 badge text-bg-info" title={`${money(p.advanceXof)} ${t('mySpace.advanceTitle')}`}>{t('mySpace.advance')} {money(p.advanceXof)}</span>}{p.unappliedCreditXof > 0 && <span className="ms-2 badge text-bg-primary" title={t('mySpace.creditTitle')}>{t('mySpace.credit')} {money(p.unappliedCreditXof)}</span>}</td>
                    <td>{t(METHOD_KEY[p.method])}</td>
                    <td className={p.status === 'REVERSED' ? 'text-decoration-line-through' : undefined}>{money(p.amountXof)}</td>
                    <td className="font-monospace small">{p.receiptNumber ?? '—'}</td>
                    <td><span className={`badge text-bg-${PAY_STATUS[p.status].badge}`}>{t(PAY_STATUS[p.status].key)}</span></td>
                    <td className="text-end">{(p.status === 'CONFIRMED' || p.status === 'REVERSED') && <button className="btn btn-sm btn-outline-primary text-nowrap" onClick={() => void downloadApiFile(`/v1/payments/${p.id}/receipt.pdf`, `${p.receiptNumber ?? 'recu-cotisation'}.pdf`, session?.token).catch((e: Error) => setError(e.message))}><i className="bi bi-file-earmark-pdf me-1" />PDF</button>}</td>
                  </tr>
                ))}
                {data.payments.length === 0 && <tr><td colSpan={8} className="text-center text-body-secondary py-4">{t('mySpace.noPayments')}</td></tr>}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === 'pen' && (
        <div className="card border-0 shadow-sm">
          <div className="table-responsive">
            <table className="table align-middle mb-0" aria-label={t('mySpace.penaltyHistory')}>
              <thead className="table-light"><tr><th>{t('mySpace.tontine')}</th><th>{t('mySpace.cycle')}</th><th>{t('mySpace.delay')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.paid')}</th><th>{t('mySpace.waived')}</th><th>{t('mySpace.remaining')}</th><th>{t('mySpace.validatedOn')}</th></tr></thead>
              <tbody>
                {(data.penalties ?? []).map((x) => (
                  <tr key={x.id}>
                    <td className="fw-medium">{x.tontineName}</td>
                    <td>{x.cycleNo}</td>
                    <td>{x.lateDays} j</td>
                    <td>{money(x.amountXof)}</td><td>{money(x.paidXof)}</td><td>{money(x.waivedXof)}</td><td className="fw-semibold">{money(x.remainingXof)}</td>
                    <td>{x.validatedAt ? new Date(x.validatedAt).toLocaleDateString(locale) : '—'}</td>
                  </tr>
                ))}
                {(data.penalties ?? []).length === 0 && <tr><td colSpan={8} className="text-center text-body-secondary py-4">{t('mySpace.noPenalties')}</td></tr>}
              </tbody>
              {(data.penalties ?? []).length > 0 && <tfoot><tr><th colSpan={6}>{t('mySpace.remainingTotal')}</th><th>{money(data.totalPenaltiesXof ?? 0)}</th><th/></tr></tfoot>}
            </table>
          </div>
        </div>
      )}

      {tab === 'tours' && (
        <div className="card border-0 shadow-sm">
          <div className="table-responsive">
            <table className="table align-middle mb-0" aria-label={t('mySpace.payoutHistory')}>
              <thead className="table-light"><tr><th>{t('mySpace.tontine')}</th><th>{t('mySpace.cycle')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.status')}</th></tr></thead>
              <tbody>
                {data.payouts.map((o) => (
                  <tr key={o.id}>
                    <td className="fw-medium">{o.tontineName}</td>
                    <td>{o.cycleNo}</td>
                    <td>{o.status === 'PAID' ? money(o.amountXof) : <>≈ {money(o.amountXof)}</>}</td>
                    <td>{o.status === 'PAID'
                      ? <span className="badge text-bg-success">{t('mySpace.receipt')}{o.paidAt ? ` ${t('mySpace.receivedOn')} ${new Date(o.paidAt).toLocaleDateString(locale)}` : ''}</span>
                      : <span className="badge text-bg-secondary">{t('mySpace.planned')}</span>}</td>
                  </tr>
                ))}
                {data.payouts.length === 0 && <tr><td colSpan={4} className="text-center text-body-secondary py-4">{t('mySpace.noPayouts')}</td></tr>}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === 'due' && (
      <div className="card border-0 shadow-sm">
        <div className="table-responsive">
          <table className="table align-middle mb-0">
            <thead className="table-light">
              <tr><th>{t('mySpace.tontine')}</th><th>{t('mySpace.cycle')}</th><th>{t('mySpace.dueDate')}</th><th>{t('mySpace.amount')}</th><th>{t('mySpace.paid')}</th><th>{t('mySpace.status')}</th></tr>
            </thead>
            <tbody>
              {currentInstallments.map((i) => (
                <tr key={i.id} className={i.overdue ? 'table-danger' : undefined}>
                  <td className="fw-medium">{i.tontineName}</td>
                  <td>{i.cycleNo}</td>
                  <td>{new Date(i.dueDate).toLocaleDateString(locale)}{i.overdue && <span className="ms-2 badge text-bg-danger">{t('mySpace.late')}</span>}</td>
                  <td>{money(i.amountDueXof)}</td>
                  <td>{money(i.amountPaidXof)}</td>
                  <td><span className={`badge text-bg-${STATUS[i.status].badge}`}>{t(STATUS[i.status].key)}</span></td>
                </tr>
              ))}
              {currentInstallments.length === 0 && <tr><td colSpan={6} className="text-center text-body-secondary py-4">{t('mySpace.noInstallments')}</td></tr>}
            </tbody>
          </table>
        </div>
      </div>
      )}
    </div>
  )
}
