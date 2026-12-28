import { useEffect, useState } from 'react'
import ConfirmModal from '../components/ConfirmModal'
import PenaltyPaymentsPanel from '../components/PenaltyPaymentsPanel'
import PartialExemptionModal from '../components/PartialExemptionModal'
import ReasonModal from '../components/ReasonModal'
import { api, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import {
  PENALTY_BADGE,
  type Penalty, type PenaltyRun, type PenaltyStatus,
} from '../lib/penalties'

type Pending =
  | { kind: 'validate'; p: Penalty }
  | { kind: 'ask'; p: Penalty }
  | { kind: 'approve'; p: Penalty }
  | { kind: 'reject'; p: Penalty }
  | { kind: 'partial-approve'; p:Penalty; exemption:PartialExemption }
  | { kind: 'partial-reject'; p:Penalty; exemption:PartialExemption }

interface PartialExemption{id:string;penaltyId:string;amountXof:number;reason:string;status:'PENDING'|'APPROVED'|'REJECTED';requestedBy:string;requestedByName:string|null;requestedAt:string;decidedBy:string|null;decidedByName:string|null;decidedAt:string|null;rejectionNote:string|null}

const PENALTY_STATUS_KEY: Record<PenaltyStatus, TranslationKey> = {
  PROPOSED: 'penalties.status.proposed', APPLIED: 'penalties.status.applied',
  EXEMPTION_REQUESTED: 'penalties.status.exemptionRequested', EXEMPTED: 'penalties.status.exempted',
}
const day = (iso: string, locale: string) => new Date(iso + 'T00:00:00').toLocaleDateString(locale)

/** Pénalités de retard : propositions de la tâche de nuit, validation et exonération motivée à deux personnes. */
export default function Penalties() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const money = (amount: number) => `${new Intl.NumberFormat(locale).format(amount)} FCFA`
  const [list, setList] = useState<Penalty[] | null>(null)
  const [filter, setFilter] = useState<PenaltyStatus | ''>('')
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [reload, setReload] = useState(0)
  const [pending, setPending] = useState<Pending | null>(null)
  const [paymentsFor, setPaymentsFor] = useState<string | null>(null)
  const[partialFor,setPartialFor]=useState<Penalty|null>(null)
  const[exemptionsFor,setExemptionsFor]=useState<string|null>(null)
  const[exemptions,setExemptions]=useState<Record<string,PartialExemption[]>>({})
  const canValidate = hasPermission(session,'PENALTY_VALIDATE')
  const canManage = hasPermission(session,'PENALTY_MANAGE')

  useEffect(() => {
    let cancelled = false
    const q = filter ? `?status=${filter}` : ''
    api<Penalty[]>(`/v1/penalties${q}`, {}, session?.token)
      .then((l) => { if (!cancelled) { setList(l); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [filter, reload, session?.token])

  async function post<T>(path: string, body?: unknown) {
    return api<T>(`/v1/penalties${path}`, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }, session?.token)
  }

  async function recalc() {
    setBusy(true)
    setError(null)
    try {
      const r = await post<PenaltyRun>('/recalculate')
      setNotice(r.skipped ? t('penalties.calculationBusy')
        : `${t('penalties.calculationDone')} ${r.created} ${t('penalties.created')} ${r.refreshed} ${t('penalties.updated')}`)
      setReload((n) => n + 1)
    } catch (e) {
      setError(e instanceof Error ? e.message : t('penalties.calculationError'))
    } finally {
      setBusy(false)
    }
  }

  async function run(fn: () => Promise<unknown>, done: string) {
    await fn()
    setPending(null)
    setNotice(done)
    setReload((n) => n + 1)
    if(exemptionsFor){try{const rows=await api<PartialExemption[]>(`/v1/penalties/${exemptionsFor}/partial-exemptions`,{},session?.token);setExemptions(v=>({...v,[exemptionsFor]:rows}))}catch{/* la liste sera rechargée à la réouverture */}}
  }

  async function loadExemptions(id:string){
    if(exemptionsFor===id){setExemptionsFor(null);return}
    try{const rows=await api<PartialExemption[]>(`/v1/penalties/${id}/partial-exemptions`,{},session?.token);setExemptions(v=>({...v,[id]:rows}));setExemptionsFor(id)}catch(e){setError(e instanceof Error?e.message:t('penalties.loadExemptionsError'))}
  }

  const totalApplied = (list ?? []).filter((p) => p.status === 'APPLIED').reduce((s, p) => s + p.remainingXof, 0)
  const toValidate = (list ?? []).filter((p) => p.status === 'PROPOSED').length
  const toDecide = (list ?? []).filter((p) => p.status === 'EXEMPTION_REQUESTED' || p.pendingExemptionAmountXof > 0).length

  return (
    <div>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      {notice && <div role="status" className="alert alert-success py-2 d-flex justify-content-between">{notice}<button className="btn-close" aria-label={t('ui.close')} onClick={() => setNotice(null)} /></div>}

      <div className="row g-3 mb-3">
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('penalties.summary.validate')}</div><div className="fs-5 fw-semibold">{toValidate}</div></div></div></div>
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('penalties.summary.decide')}</div><div className="fs-5 fw-semibold">{toDecide}</div></div></div></div>
        <div className="col-sm-4"><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('penalties.summary.balance')}</div><div className="fs-5 fw-semibold">{money(totalApplied)}</div></div></div></div>
      </div>

      <div className="d-flex flex-wrap gap-2 justify-content-between align-items-center mb-3">
        <p className="mb-0 text-body-secondary small">
          {t('penalties.introStart')} <strong>{t('penalties.proposal')}</strong> {t('penalties.introMiddle')}
          <strong>{t('penalties.reason')}</strong> {t('penalties.andApproval')} <strong>{t('penalties.otherPerson')}</strong> {t('penalties.introEnd')}
        </p>
        <div className="d-flex gap-2">
          <select className="form-select form-select-sm" aria-label={t('penalties.filter')} value={filter} onChange={(e) => setFilter(e.target.value as PenaltyStatus | '')}>
            <option value="">{t('penalties.allStatuses')}</option>
            {(Object.keys(PENALTY_BADGE) as PenaltyStatus[]).map((s) => <option key={s} value={s}>{t(PENALTY_STATUS_KEY[s])}</option>)}
          </select>
          {canManage&&<button className="btn btn-primary btn-sm text-nowrap" onClick={recalc} disabled={busy}><i className="bi bi-arrow-clockwise me-1" />{t('penalties.recalculate')}</button>}
        </div>
      </div>

      <div className="card border-0 shadow-sm">
        <div className="table-responsive">
          <table className="table align-middle mb-0" aria-label={t('penalties.table')}>
            <thead className="table-light"><tr><th>{t('penalties.member')}</th><th>{t('penalties.tontine')}</th><th>{t('penalties.cycle')}</th><th>{t('penalties.dueDate')}</th><th>{t('penalties.delay')}</th><th>{t('penalties.amount')}</th><th>{t('penalties.paid')}</th><th>{t('penalties.waived')}</th><th>{t('penalties.remaining')}</th><th>{t('penalties.status')}</th><th /></tr></thead>
            <tbody>
              {(list ?? []).map((p) => {
                const mine = p.exemptionRequestedBy === session?.userId
                return (
                  <tr key={p.id}>
                    <td className="fw-medium">{p.memberName}</td>
                    <td>{p.tontineName}</td>
                    <td>{p.cycleNo}</td>
                    <td>{day(p.dueDate, locale)}</td>
                    <td>{p.lateDays} {t('penalties.daysShort')}</td>
                    <td>{money(p.amountXof)}</td><td>{money(p.paidXof)}</td><td>{money(p.waivedXof)}</td><td className="fw-semibold">{money(p.remainingXof)}</td>
                    <td>
                      <span className={`badge text-bg-${PENALTY_BADGE[p.status]}`}>{t(PENALTY_STATUS_KEY[p.status])}</span>
                      {p.exemptionReason && (
                        <div className="small text-body-secondary mt-1">« {p.exemptionReason} »{p.exemptionRequestedByName ? ` — ${p.exemptionRequestedByName}` : ''}</div>
                      )}
                      {p.pendingExemptionAmountXof>0&&<div className="small text-warning-emphasis mt-1">{t('penalties.pendingPartial')} {money(p.pendingExemptionAmountXof)}</div>}
                    </td>
                    <td className="text-end text-nowrap">
                      {p.status === 'PROPOSED' && (
                        <>
                          {canValidate && <button className="btn btn-sm btn-success me-1" onClick={() => setPending({ kind: 'validate', p })}>{t('penalties.validate')}</button>}
                          {canManage&&<button className="btn btn-sm btn-outline-secondary" onClick={() => setPending({ kind: 'ask', p })}>{t('penalties.requestExemption')}</button>}
                        </>
                      )}
                      {p.status === 'EXEMPTION_REQUESTED' && canValidate && (
                        <>
                          <button className="btn btn-sm btn-success me-1" disabled={mine} title={mine ? t('penalties.cannotApproveOwn') : undefined}
                            onClick={() => setPending({ kind: 'approve', p })}>{t('penalties.approve')}</button>
                          <button className="btn btn-sm btn-outline-danger" onClick={() => setPending({ kind: 'reject', p })}>{t('penalties.reject')}</button>
                        </>
                      )}
                      {p.status === 'APPLIED' && <div className="d-flex justify-content-end gap-1 flex-wrap">
                        {(canManage||canValidate)&&<button className="btn btn-sm btn-outline-secondary" onClick={()=>loadExemptions(p.id)}>{exemptionsFor===p.id?t('penalties.closeRequests'):t('penalties.exemptionRequests')}</button>}
                        {canManage&&p.remainingXof>0&&p.pendingExemptionAmountXof===0&&<button className="btn btn-sm btn-outline-warning" onClick={()=>setPartialFor(p)}>{t('penalties.exemptBalance')}</button>}
                        {(canManage||canValidate)&&p.remainingXof>0&&<button className="btn btn-sm btn-outline-primary" onClick={() => setPaymentsFor(paymentsFor === p.id ? null : p.id)}>{paymentsFor === p.id ? t('penalties.close') : t('penalties.collections')}</button>}
                      </div>}
                    </td>
                  </tr>
                )
              })}
              {(list ?? []).filter(p => p.id === exemptionsFor).map(p => <tr key={`${p.id}-exemptions`}><td colSpan={11} className="p-0"><div className="p-3 bg-body-tertiary"><strong>{t('penalties.requestsAfterApplication')}</strong>{!exemptions[p.id]?.length?<div className="small text-body-secondary mt-2">{t('penalties.noRequests')}</div>:<div className="table-responsive mt-2"><table className="table table-sm align-middle mb-0"><thead><tr><th>{t('penalties.request')}</th><th>{t('penalties.amount')}</th><th>{t('penalties.reason')}</th><th>{t('penalties.exemptionStatus')}</th><th/></tr></thead><tbody>{exemptions[p.id].map(x=><tr key={x.id}><td>{x.requestedByName||t('penalties.responsible')}<div className="small text-body-secondary">{new Date(x.requestedAt).toLocaleString(locale)}</div></td><td>{money(x.amountXof)}</td><td>{x.reason}</td><td>{x.status==='PENDING'?t('penalties.decide'):x.status==='APPROVED'?t('penalties.approved'):t('penalties.rejected')}{x.rejectionNote&&<div className="small text-body-secondary">{x.rejectionNote}</div>}</td><td className="text-end text-nowrap">{x.status==='PENDING'&&canValidate&&<><button className="btn btn-sm btn-success me-1" disabled={x.requestedBy===session?.userId} onClick={()=>setPending({kind:'partial-approve',p,exemption:x})}>{t('penalties.approve')}</button><button className="btn btn-sm btn-outline-danger" onClick={()=>setPending({kind:'partial-reject',p,exemption:x})}>{t('penalties.reject')}</button></>}</td></tr>)}</tbody></table></div>}</div></td></tr>)}
              {(list ?? []).filter(p => p.id === paymentsFor).map(p => <tr key={`${p.id}-payments`}><td colSpan={11} className="p-0"><PenaltyPaymentsPanel penaltyId={p.id} amountXof={p.amountXof-p.waivedXof} onChange={() => setReload(n => n + 1)} /></td></tr>)}
              {list && list.length === 0 && <tr><td colSpan={11} className="text-center text-body-secondary py-4">{t('penalties.noPenalty')}</td></tr>}
              {!list && !error && <tr><td colSpan={11} className="text-center text-body-secondary py-4">{t('penalties.loading')}</td></tr>}
            </tbody>
          </table>
        </div>
      </div>

      {pending?.kind === 'validate' && (
        <ConfirmModal
          title={t('penalties.validateTitle')}
          text={`${pending.p.memberName} · ${t('penalties.cycle').toLowerCase()} ${pending.p.cycleNo} · ${pending.p.lateDays} ${t('penalties.daysShort')} : ${money(pending.p.amountXof)}. ${t('penalties.validatedText')}`}
          confirmLabel={t('penalties.validate')}
          onClose={() => setPending(null)}
          onConfirm={() => run(() => post(`/${pending.p.id}/validate`, { amountXof: pending.p.amountXof }), t('penalties.validatedNotice'))}
        />
      )}
      {pending?.kind === 'ask' && (
        <ReasonModal
          title={t('penalties.requestTitle')}
          intro={`${t('penalties.amount')} : ${money(pending.p.amountXof)} · ${pending.p.memberName}. ${t('penalties.anotherApprover')}`}
          confirmLabel={t('penalties.sendRequest')}
          onClose={() => setPending(null)}
          onConfirm={(reason) => run(() => post(`/${pending.p.id}/exemption`, { reason }), t('penalties.requestedNotice'))}
        />
      )}
      {pending?.kind === 'approve' && (
        <ConfirmModal
          title={t('penalties.approveTitle')}
          text={`${pending.p.memberName} ${t('penalties.wontPay')} ${money(pending.p.amountXof)}. ${t('penalties.reasonLabel')} « ${pending.p.exemptionReason} ». ${t('penalties.finalDecision')}`}
          confirmLabel={t('penalties.approve')}
          onClose={() => setPending(null)}
          onConfirm={() => run(() => post(`/${pending.p.id}/exemption/approve`), t('penalties.approvedNotice'))}
        />
      )}
      {pending?.kind === 'reject' && (
        <ReasonModal
          title={t('penalties.rejectTitle')}
          intro={`${t('penalties.amount')} ${money(pending.p.amountXof)} : ${t('penalties.proposalAgain')}`}
          confirmLabel={t('penalties.reject')}
          danger
          onClose={() => setPending(null)}
          onConfirm={(reason) => run(() => post(`/${pending.p.id}/exemption/reject`, { reason }), t('penalties.rejectedNotice'))}
        />
      )}
      {partialFor&&<PartialExemptionModal memberName={partialFor.memberName} remainingXof={partialFor.remainingXof} onClose={()=>setPartialFor(null)} onConfirm={async(amountXof,reason)=>{await post(`/${partialFor.id}/partial-exemptions`,{amountXof,reason});setPartialFor(null);setNotice(t('penalties.partialRequestNotice'));setReload(n=>n+1);if(exemptionsFor===partialFor.id){const rows=await api<PartialExemption[]>(`/v1/penalties/${partialFor.id}/partial-exemptions`,{},session?.token);setExemptions(v=>({...v,[partialFor.id]:rows}))}}}/>}
      {pending?.kind==='partial-approve'&&<ConfirmModal title={t('penalties.approveTitle')} text={`${pending.p.memberName} ${t('penalties.partialText')} ${money(pending.exemption.amountXof)} ${t('penalties.onAppliedPenalty')}`} confirmLabel={t('penalties.approve')} onClose={()=>setPending(null)} onConfirm={()=>run(()=>post(`/partial-exemptions/${pending.exemption.id}/approve`),t('penalties.partialApprovedNotice'))}/>}
      {pending?.kind==='partial-reject'&&<ReasonModal title={t('penalties.rejectTitle')} intro={`${pending.p.memberName} ${t('penalties.partialReason')} ${money(pending.exemption.amountXof)} ${t('penalties.partialReasonEnd')}`} confirmLabel={t('penalties.reject')} danger onClose={()=>setPending(null)} onConfirm={reason=>run(()=>post(`/partial-exemptions/${pending.exemption.id}/reject`,{reason}),t('penalties.partialRejectedNotice'))}/>}
    </div>
  )
}
