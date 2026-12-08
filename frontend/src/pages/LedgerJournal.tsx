import { useEffect, useState } from 'react'
import { api, downloadApiFile, fcfa } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import type { Tontine } from '../lib/tontines'

type Account = 'CASH' | 'BANK' | 'MOBILE_MONEY'
type EntryType = 'CONTRIBUTION'|'PENALTY'|'PAYOUT'|'EXPENSE'|'LOAN'|'REFUND'|'ADJUSTMENT'|'REVERSAL'
interface Entry { id:string; createdAt:string; accountType:Account; fundScope:'TONTINE'|'ORGANIZATION'; tontineId:string|null; entryType:EntryType; direction:'IN'|'OUT'; amountXof:number; reference:string; description:string|null; memberId:string|null; reversalOf:string|null }
interface Journal { balances:{accountType:Account;balanceXof:number}[]; entries:{content:Entry[];totalPages:number;number:number;totalElements:number} }
interface Payment { id:string; amountXof:number; method:'CASH'|'WAVE'|'ORANGE_MONEY'|'FREE_MONEY'; status:string; providerRef:string|null; paidAt:string }

const accounts:Record<Account,TranslationKey>={CASH:'ledger.cash',BANK:'ledger.bank',MOBILE_MONEY:'ledger.mobile'}
const types:Record<EntryType,TranslationKey>={CONTRIBUTION:'ledger.type.contribution',PENALTY:'ledger.type.penalty',PAYOUT:'ledger.type.payout',EXPENSE:'ledger.type.expense',LOAN:'ledger.type.loan',REFUND:'ledger.type.refund',ADJUSTMENT:'ledger.type.adjustment',REVERSAL:'ledger.type.reversal'}
const methods:Record<Payment['method'],TranslationKey>={CASH:'payment.method.cash',WAVE:'payment.method.wave',ORANGE_MONEY:'payment.method.orange',FREE_MONEY:'payment.method.free'}

export default function LedgerJournal(){
  const {session}=useAuth()
  const {language,t}=useLanguage()
  const [journal,setJournal]=useState<Journal|null>(null)
  const [payments,setPayments]=useState<Payment[]>([])
  const [tontines,setTontines]=useState<Tontine[]>([])
  const [account,setAccount]=useState('')
  const [scope,setScope]=useState('')
  const [tontineId,setTontineId]=useState('')
  const [type,setType]=useState('')
  const [from,setFrom]=useState('')
  const [to,setTo]=useState('')
  const [page,setPage]=useState(0)
  const [observed,setObserved]=useState<Record<string,string>>({})
  const [busy,setBusy]=useState<string|null>(null)
  const [notice,setNotice]=useState('')
  const [error,setError]=useState('')
  const [exporting,setExporting]=useState(false)
  const locale=language==='wo'?'wo-SN':'fr-FR'

  const reload=()=>{
    const q=new URLSearchParams({page:String(page),size:'50'})
    if(account)q.set('account',account)
    if(scope)q.set('scope',scope)
    if(scope==='TONTINE'&&tontineId)q.set('tontineId',tontineId)
    if(type)q.set('type',type)
    if(from)q.set('from',from)
    if(to)q.set('to',to)
    Promise.all([api<Journal>(`/v1/ledger?${q}`,{},session?.token),api<Payment[]>('/v1/payments/pending',{},session?.token),api<Tontine[]>('/v1/tontines',{},session?.token)])
      .then(([j,p,tontineList])=>{setJournal(j);setPayments(p);setTontines(tontineList);setError('')})
      .catch((e:Error)=>setError(e.message))
  }
  useEffect(()=>{reload()},[page,account,scope,tontineId,type,from,to,session?.token])

  async function reconcile(p:Payment){
    const ref=observed[p.id]?.trim()
    if(!ref)return
    setBusy(p.id);setError('')
    try{
      await api(`/v1/payments/${p.id}/reconcile`,{method:'POST',body:JSON.stringify({providerRef:ref})},session?.token)
      setNotice(t('ledger.reconciled'));setObserved(v=>({...v,[p.id]:''}));reload()
    }catch(e){setError(e instanceof Error?e.message:t('ledger.reconcileFailed'))}
    finally{setBusy(null)}
  }
  function exportFilters(){
    const q=new URLSearchParams()
    if(account)q.set('account',account)
    if(scope)q.set('scope',scope)
    if(scope==='TONTINE'&&tontineId)q.set('tontineId',tontineId)
    if(type)q.set('type',type)
    if(from)q.set('from',from)
    if(to)q.set('to',to)
    return q
  }
  async function exportFile(path:string,name:string){
    setExporting(true);setError('')
    try{await downloadApiFile(`/v1/ledger/${path}?${exportFilters()}`,name,session?.token)}
    catch(e){setError(e instanceof Error?e.message:t('ledger.exportFailed'))}
    finally{setExporting(false)}
  }

  return <div>
    {error&&<div className="alert alert-danger py-2" role="alert">{error}<button className="btn-close float-end" aria-label={t('ui.close')} onClick={()=>setError('')}/></div>}
    {notice&&<div className="alert alert-success py-2" role="status">{notice}<button className="btn-close float-end" aria-label={t('ui.close')} onClick={()=>setNotice('')}/></div>}

    <section aria-label={t('ledger.balances')} className="row g-3 mb-3">
      {(['CASH','BANK','MOBILE_MONEY'] as Account[]).map(a=><div className="col-md-4" key={a}><div className="card border-0 shadow-sm"><div className="card-body"><div className="small text-body-secondary">{t('ledger.balance')} · {t(accounts[a])}</div><div className="fs-4 fw-semibold">{fcfa(journal?.balances.find(b=>b.accountType===a)?.balanceXof??0)}</div></div></div></div>)}
    </section>

    <section className="card border-0 shadow-sm mb-3"><div className="card-body">
      <h2 className="h6">{t('ledger.pendingTitle')}</h2><p className="small text-body-secondary">{t('ledger.pendingIntro')}</p>
      {!payments.length?<div className="text-body-secondary">{t('ledger.noPending')}</div>:<div className="table-responsive"><table className="table table-sm align-middle mb-0"><thead><tr><th>{t('ledger.date')}</th><th>{t('ledger.operator')}</th><th>{t('ledger.amount')}</th><th>{t('ledger.declaredRef')}</th><th>{t('ledger.statementRef')}</th><th/></tr></thead><tbody>
        {payments.map(p=><tr key={p.id}><td>{new Date(p.paidAt).toLocaleString(locale)}</td><td>{t(methods[p.method])}</td><td>{fcfa(p.amountXof)}</td><td>{p.providerRef||'—'}</td><td><input className="form-control form-control-sm" aria-label={t('ledger.statementAria')} value={observed[p.id]??''} onChange={e=>setObserved(v=>({...v,[p.id]:e.target.value}))}/></td><td><button className="btn btn-sm btn-primary" disabled={!observed[p.id]?.trim()||busy===p.id} onClick={()=>reconcile(p)}>{busy===p.id?t('ledger.verifying'):t('ledger.reconcile')}</button></td></tr>)}
      </tbody></table></div>}
    </div></section>

    <section className="card border-0 shadow-sm"><div className="card-body border-bottom">
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3"><h2 className="h6 mb-0">{t('ledger.title')}</h2><div className="d-flex flex-wrap gap-2">
        <button type="button" className="btn btn-sm btn-outline-primary" onClick={()=>void exportFile('export.csv','journal-financier.csv')} disabled={exporting}><i className="bi bi-download me-1"/>{exporting?t('ledger.prepare'):t('ledger.exportCsv')}</button>
        <button type="button" className="btn btn-sm btn-outline-success" onClick={()=>void exportFile('export.xlsx','journal-financier.xlsx')} disabled={exporting}><i className="bi bi-file-earmark-spreadsheet me-1"/>{exporting?t('ledger.prepare'):t('ledger.exportExcel')}</button>
        <button type="button" className="btn btn-sm btn-outline-secondary" onClick={()=>void exportFile('export.pdf','rapport-grand-livre.pdf')} disabled={exporting}><i className="bi bi-file-earmark-pdf me-1"/>{exporting?t('ledger.prepare'):t('ledger.exportPdf')}</button>
      </div></div>
      <div className="row g-2">
        <div className="col-sm-2"><label className="form-label" htmlFor="j-account">{t('ledger.account')}</label><select id="j-account" className="form-select" value={account} onChange={e=>{setPage(0);setAccount(e.target.value)}}><option value="">{t('ledger.all')}</option>{Object.entries(accounts).map(([k,v])=><option value={k} key={k}>{t(v)}</option>)}</select></div>
        <div className="col-sm-2"><label className="form-label" htmlFor="j-scope">{t('ledger.cashScope')}</label><select id="j-scope" className="form-select" value={scope} onChange={e=>{setPage(0);setScope(e.target.value);setTontineId('')}}><option value="">{t('ledger.allFem')}</option><option value="TONTINE">{t('ledger.tontine')}</option><option value="ORGANIZATION">{t('ledger.general')}</option></select></div>
        {scope==='TONTINE'&&<div className="col-sm-2"><label className="form-label" htmlFor="j-tontine">{t('ledger.tontine')}</label><select id="j-tontine" className="form-select" value={tontineId} onChange={e=>{setPage(0);setTontineId(e.target.value)}}><option value="">{t('ledger.allFem')}</option>{tontines.map(tontine=><option key={tontine.id} value={tontine.id}>{tontine.name}</option>)}</select></div>}
        <div className="col-sm-2"><label className="form-label" htmlFor="j-type">{t('ledger.operation')}</label><select id="j-type" className="form-select" value={type} onChange={e=>{setPage(0);setType(e.target.value)}}><option value="">{t('ledger.allFem')}</option>{Object.entries(types).map(([k,v])=><option value={k} key={k}>{t(v)}</option>)}</select></div>
        <div className="col-sm-2"><label className="form-label" htmlFor="j-from">{t('ledger.from')}</label><input id="j-from" type="date" className="form-control" value={from} onChange={e=>{setPage(0);setFrom(e.target.value)}}/></div>
        <div className="col-sm-2"><label className="form-label" htmlFor="j-to">{t('ledger.to')}</label><input id="j-to" type="date" className="form-control" value={to} onChange={e=>{setPage(0);setTo(e.target.value)}}/></div>
      </div>
    </div>
    <div className="table-responsive"><table className="table table-hover align-middle mb-0"><thead className="table-light"><tr><th>{t('ledger.date')}</th><th>{t('ledger.scope')}</th><th>{t('ledger.operation')}</th><th>{t('ledger.reference')}</th><th>{t('ledger.details')}</th><th className="text-end">{t('ledger.inflow')}</th><th className="text-end">{t('ledger.outflow')}</th></tr></thead><tbody>
      {journal?.entries.content.map(e=><tr key={e.id}><td className="text-nowrap">{new Date(e.createdAt).toLocaleString(locale)}</td><td>{e.fundScope==='ORGANIZATION'?t('ledger.generalScope'):t('ledger.tontineScope')}<div className="small text-body-secondary">{t(accounts[e.accountType])}</div></td><td>{t(types[e.entryType])}</td><td>{e.reference}</td><td>{e.description||'—'}{e.reversalOf&&<div className="small text-body-secondary">{t('ledger.reversalRecorded')}</div>}</td><td className="text-end">{e.direction==='IN'?fcfa(e.amountXof):'—'}</td><td className="text-end">{e.direction==='OUT'?fcfa(e.amountXof):'—'}</td></tr>)}
      {journal?.entries.content.length===0&&<tr><td colSpan={7} className="text-center py-4 text-body-secondary">{t('ledger.empty')}</td></tr>}
    </tbody></table></div>
    <div className="card-footer bg-white d-flex justify-content-between align-items-center"><span className="small text-body-secondary">{journal?.entries.totalElements??0} {t('ledger.entryCount')}</span><div><button className="btn btn-sm btn-outline-secondary me-2" disabled={!journal||journal.entries.number===0} onClick={()=>setPage(p=>p-1)}>{t('ledger.previous')}</button><button className="btn btn-sm btn-outline-secondary" disabled={!journal||journal.entries.number+1>=journal.entries.totalPages} onClick={()=>setPage(p=>p+1)}>{t('ledger.next')}</button></div></div>
    </section>
  </div>
}
