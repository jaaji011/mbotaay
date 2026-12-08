import { useState, type FormEvent } from 'react'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

export default function PartialExemptionModal({memberName,remainingXof,onClose,onConfirm}:{memberName:string;remainingXof:number;onClose:()=>void;onConfirm:(amountXof:number,reason:string)=>Promise<void>}){
  const {language,t}=useLanguage();const locale=language==='wo'?'wo-SN':'fr-FR';const money=(amount:number)=>`${new Intl.NumberFormat(locale).format(amount)} FCFA`
  const[amount,setAmount]=useState(String(remainingXof));const[reason,setReason]=useState('');const[error,setError]=useState('');const[busy,setBusy]=useState(false)
  async function submit(e:FormEvent){e.preventDefault();setBusy(true);setError('');try{await onConfirm(Number(amount),reason.trim())}catch(err){setError(err instanceof Error?err.message:t('partialExemption.failed'));setBusy(false)}}
  return <Modal size="md" title={t('partialExemption.title')} onClose={onClose} footer={<><button type="button" className="btn btn-light" onClick={onClose}>{t('partialExemption.back')}</button><button type="submit" form="partial-exemption-form" className="btn btn-primary" disabled={busy||!reason.trim()||Number(amount)<=0||Number(amount)>remainingXof}>{busy?t('partialExemption.sending'):t('partialExemption.send')}</button></>}>
    <form id="partial-exemption-form" onSubmit={submit}>{error&&<div role="alert" className="alert alert-danger py-2">{error}</div>}<p>{t('partialExemption.introBefore')} {memberName}. {t('partialExemption.introAfter')}</p><div className="mb-3"><label className="form-label" htmlFor="exemption-amount">{t('partialExemption.amount')}</label><input id="exemption-amount" className="form-control" type="number" min="1" max={remainingXof} step="1" required value={amount} onChange={e=>setAmount(e.target.value)}/><div className="form-text">{t('partialExemption.available')} {money(remainingXof)}.</div></div><label className="form-label" htmlFor="exemption-reason">{t('partialExemption.reason')}</label><textarea id="exemption-reason" className="form-control" rows={3} minLength={5} maxLength={500} required value={reason} onChange={e=>setReason(e.target.value)}/></form>
  </Modal>
}
