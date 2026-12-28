import { useEffect, useState, type FormEvent } from 'react'
import ConfirmModal from '../components/ConfirmModal'
import ReasonModal from '../components/ReasonModal'
import { api, fcfa, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import type { Tontine } from '../lib/tontines'

type FundScope = 'TONTINE' | 'ORGANIZATION'
type AccountType = 'CASH'|'BANK'|'MOBILE_MONEY'
type Status = 'PENDING_VALIDATION' | 'VALIDATED' | 'REVERSED' | 'CANCELLED'
interface Expense { id: string; fundScope: FundScope; accountType: AccountType; tontineId: string|null; tontineName: string|null; category: string; description: string; amountXof: number; status: Status; createdBy: string; createdByName: string; validatedBy: string|null; validatedByName: string|null; createdAt: string; validatedAt: string|null }
type PendingAction = { expense: Expense; action: 'validate'|'reject'|'reverse' }
const statusKey: Record<Status,TranslationKey> = { PENDING_VALIDATION:'expense.status.pending', VALIDATED:'expense.status.validated', REVERSED:'expense.status.reversed', CANCELLED:'expense.status.cancelled' }
const accountKey: Record<AccountType,TranslationKey> = { CASH:'ledger.cash', BANK:'ledger.bank', MOBILE_MONEY:'ledger.mobile' }
const badges: Record<Status,string> = { PENDING_VALIDATION:'warning', VALIDATED:'success', REVERSED:'secondary', CANCELLED:'danger' }

export default function Expenses() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const canCreate = hasPermission(session,'EXPENSE_MANAGE')
  const canValidate = hasPermission(session,'EXPENSE_VALIDATE')
  const [rows,setRows] = useState<Expense[]|null>(null)
  const [tontines,setTontines] = useState<Tontine[]>([])
  const [scope,setScope] = useState<FundScope>('TONTINE')
  const [accountType,setAccountType] = useState<AccountType>('CASH')
  const [tontineId,setTontineId] = useState('')
  const [category,setCategory] = useState('')
  const [description,setDescription] = useState('')
  const [amount,setAmount] = useState('')
  const [error,setError] = useState<string|null>(null)
  const [notice,setNotice] = useState<string|null>(null)
  const [busy,setBusy] = useState(false)
  const [reload,setReload] = useState(0)
  const [pending,setPending] = useState<PendingAction|null>(null)

  useEffect(()=>{
    let cancelled=false
    Promise.all([api<Expense[]>('/v1/expenses',{},session?.token),api<Tontine[]>('/v1/tontines',{},session?.token)])
      .then(([expenses,tontineList])=>{if(!cancelled){setRows(expenses);setTontines(tontineList);setError(null)}})
      .catch((e:Error)=>{if(!cancelled)setError(e.message)})
    return ()=>{cancelled=true}
  },[reload,session?.token])

  async function submit(e:FormEvent) {
    e.preventDefault();setBusy(true);setError(null);setNotice(null)
    try {
      await api<Expense>('/v1/expenses',{method:'POST',body:JSON.stringify({fundScope:scope,accountType,tontineId:scope==='TONTINE'?tontineId:null,category,description,amountXof:Number(amount)})},session?.token)
      setCategory('');setDescription('');setAmount('');setNotice(t('expense.createdNotice'));setReload(n=>n+1)
    } catch(e) { setError(e instanceof Error?e.message:'Une erreur est survenue.') }
    finally { setBusy(false) }
  }
  async function act(body?:{reason:string}) {
    if(!pending)return
    const path=`/v1/expenses/${pending.expense.id}/${pending.action}`
    await api<Expense>(path,{method:'POST',body:body?JSON.stringify(body):undefined},session?.token)
    setPending(null)
    setNotice(pending.action==='validate'?t('expense.validatedNotice'):pending.action==='reverse'?t('expense.reversedNotice'):t('expense.rejectedNotice'))
    setReload(n=>n+1)
  }

  return <div>
    {error&&<div role="alert" className="alert alert-danger py-2">{error}<button className="btn-close float-end" aria-label={t('ui.close')} onClick={()=>setError(null)}/></div>}
    {notice&&<div role="status" className="alert alert-success py-2 d-flex justify-content-between">{notice}<button className="btn-close" aria-label={t('ui.close')} onClick={()=>setNotice(null)}/></div>}
    {canCreate&&<div className="card border-0 shadow-sm mb-3"><div className="card-body">
      <h2 className="h6">{t('expense.register')}</h2>
      <p className="small text-body-secondary">{t('expense.validationInfo')}</p>
      <form className="row g-2" onSubmit={submit}>
        <div className="col-md-3"><label className="form-label" htmlFor="expense-scope">{t('expense.accountToDebit')}</label><select id="expense-scope" className="form-select" value={scope} onChange={e=>setScope(e.target.value as FundScope)}><option value="TONTINE">{t('expense.tontineCash')}</option><option value="ORGANIZATION">{t('expense.generalCash')}</option></select></div>
        <div className="col-md-2"><label className="form-label" htmlFor="expense-account">{t('ledger.account')}</label><select id="expense-account" className="form-select" value={accountType} onChange={e=>setAccountType(e.target.value as AccountType)}>{(['CASH','BANK','MOBILE_MONEY'] as AccountType[]).map(account=><option key={account} value={account}>{t(accountKey[account])}</option>)}</select></div>
        {scope==='TONTINE'&&<div className="col-md-3"><label className="form-label" htmlFor="expense-tontine">{t('nav.tontines')}</label><select id="expense-tontine" className="form-select" required value={tontineId} onChange={e=>setTontineId(e.target.value)}><option value="">{t('expense.choose')}</option>{tontines.filter(tontine=>tontine.status!=='CLOSED').map(tontine=><option key={tontine.id} value={tontine.id}>{tontine.name}</option>)}</select></div>}
        <div className="col-md-2"><label className="form-label" htmlFor="expense-category">{t('expense.category')}</label><input id="expense-category" className="form-control" required minLength={2} maxLength={80} value={category} onChange={e=>setCategory(e.target.value)} placeholder={t('expense.categoryPlaceholder')}/></div>
        <div className="col-md-2"><label className="form-label" htmlFor="expense-amount">{t('expense.amount')}</label><input id="expense-amount" className="form-control" required type="number" min="1" step="1" value={amount} onChange={e=>setAmount(e.target.value)}/></div>
        <div className="col-md-2 d-flex align-items-end"><button className="btn btn-primary w-100" disabled={busy}>{busy?t('ui.saving'):t('expense.submit')}</button></div>
        <div className="col-12"><label className="form-label" htmlFor="expense-description">{t('expense.reasonDetail')}</label><textarea id="expense-description" className="form-control" required minLength={2} maxLength={500} rows={2} value={description} onChange={e=>setDescription(e.target.value)} /></div>
      </form>
    </div></div>}
    <div className="card border-0 shadow-sm"><div className="table-responsive"><table className="table align-middle mb-0" aria-label={t('expense.expenses')}>
      <thead className="table-light"><tr><th>{t('expense.date')}</th><th>{t('ledger.scope')}</th><th>{t('expense.details')}</th><th>{t('expense.amount')}</th><th>{t('payouts.status')}</th><th>{t('expense.registeredBy')}</th><th/></tr></thead>
      <tbody>{rows?.map(expense=><tr key={expense.id}>
        <td className="text-nowrap">{new Date(expense.createdAt).toLocaleDateString(locale)}</td>
        <td>{expense.fundScope==='ORGANIZATION'?t('ledger.generalScope'):expense.tontineName}<div className="small text-body-secondary">{t(accountKey[expense.accountType])}</div></td>
        <td><strong>{expense.category}</strong><div className="small text-body-secondary">{expense.description}</div></td>
        <td>{fcfa(expense.amountXof)}</td>
        <td><span className={`badge text-bg-${badges[expense.status]}`}>{t(statusKey[expense.status])}</span>{expense.validatedByName&&<div className="small text-body-secondary">{t('payouts.validatedBy')} {expense.validatedByName}</div>}</td>
        <td>{expense.createdByName}</td>
        <td className="text-end text-nowrap">{expense.status==='PENDING_VALIDATION'&&canValidate&&<><button className="btn btn-sm btn-success me-1" disabled={expense.createdBy===session?.userId} onClick={()=>setPending({expense,action:'validate'})}>{t('payouts.validate')}</button><button className="btn btn-sm btn-outline-danger" onClick={()=>setPending({expense,action:'reject'})}>{t('expense.reject')}</button></>}{expense.status==='VALIDATED'&&canValidate&&<button className="btn btn-sm btn-outline-danger" onClick={()=>setPending({expense,action:'reverse'})}>{t('payouts.reverse')}</button>}</td>
      </tr>)}{rows?.length===0&&<tr><td colSpan={7} className="text-center text-body-secondary py-4">{t('expense.none')}</td></tr>}{!rows&&!error&&<tr><td colSpan={7} className="text-center text-body-secondary py-4">{t('payouts.loading')}</td></tr>}</tbody>
    </table></div></div>
    {pending?.action==='validate'&&<ConfirmModal title={t('expense.validating')} text={`${pending.expense.category} · ${fcfa(pending.expense.amountXof)} ${t('expense.validateText')} ${pending.expense.fundScope==='ORGANIZATION'?t('expense.generalCashThe'):pending.expense.tontineName}. ${t('expense.final')}`} confirmLabel={t('expense.validateDebit')} onClose={()=>setPending(null)} onConfirm={()=>act()}/>}
    {pending?.action==='reject'&&<ReasonModal title={t('expense.reject')} intro={`${pending.expense.category} · ${fcfa(pending.expense.amountXof)}. ${t('expense.rejectIntro')}`} confirmLabel={t('expense.reject')} danger onClose={()=>setPending(null)} onConfirm={reason=>act({reason})}/>}
    {pending?.action==='reverse'&&<ReasonModal title={t('expense.reverse')} intro={`${t('expense.reverseIntroBefore')} ${fcfa(pending.expense.amountXof)} ${t('expense.reverseIntroAfter')}`} confirmLabel={t('payouts.reverse')} danger onClose={()=>setPending(null)} onConfirm={reason=>act({reason})}/>}
  </div>
}
