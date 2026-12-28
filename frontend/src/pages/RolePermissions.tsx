import { useEffect, useState } from 'react'
import { api, type Role } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'

type Permission='MEMBER_READ'|'MEMBER_WRITE'|'TONTINE_READ'|'TONTINE_WRITE'|'PAYMENT_RECORD'|'PAYMENT_CONFIRM'|'PAYMENT_REVERSE'|'PAYOUT_MANAGE'|'PAYOUT_VALIDATE'|'LEDGER_READ'|'DASHBOARD_READ'|'PENALTY_MANAGE'|'PENALTY_VALIDATE'|'EXPENSE_MANAGE'|'EXPENSE_VALIDATE'|'LOAN_MANAGE'|'LOAN_VALIDATE'
interface Config{role:Role;permissions:Permission[]}
const roles:Role[]=['PRESIDENT','TREASURER','SECRETARY','COLLECTOR']
const roleLabels:Record<Role,TranslationKey>={PLATFORM_ADMIN:'permissions.role.platformAdmin',ORG_ADMIN:'permissions.role.orgAdmin',PRESIDENT:'permissions.role.president',TREASURER:'permissions.role.treasurer',SECRETARY:'permissions.role.secretary',COLLECTOR:'permissions.role.collector',MEMBER:'permissions.role.member'}
const groups:{title:TranslationKey;items:{id:Permission;label:TranslationKey}[]}[]=[
  {title:'permissions.group.consultation',items:[{id:'MEMBER_READ',label:'permissions.memberRead'},{id:'MEMBER_WRITE',label:'permissions.memberWrite'},{id:'TONTINE_READ',label:'permissions.tontineRead'},{id:'TONTINE_WRITE',label:'permissions.tontineWrite'},{id:'DASHBOARD_READ',label:'permissions.dashboardRead'},{id:'LEDGER_READ',label:'permissions.ledgerRead'}]},
  {title:'permissions.group.contributions',items:[{id:'PAYMENT_RECORD',label:'permissions.paymentRecord'},{id:'PAYMENT_CONFIRM',label:'permissions.paymentConfirm'},{id:'PAYMENT_REVERSE',label:'permissions.paymentReverse'},{id:'PAYOUT_MANAGE',label:'permissions.payoutManage'},{id:'PAYOUT_VALIDATE',label:'permissions.payoutValidate'}]},
  {title:'permissions.group.financial',items:[{id:'PENALTY_MANAGE',label:'permissions.penaltyManage'},{id:'PENALTY_VALIDATE',label:'permissions.penaltyValidate'},{id:'EXPENSE_MANAGE',label:'permissions.expenseManage'},{id:'EXPENSE_VALIDATE',label:'permissions.expenseValidate'},{id:'LOAN_MANAGE',label:'permissions.loanManage'},{id:'LOAN_VALIDATE',label:'permissions.loanValidate'}]},
]
const defaults:Record<Role,Permission[]>={PRESIDENT:['MEMBER_READ','TONTINE_READ','PAYMENT_CONFIRM','PAYMENT_REVERSE','PAYOUT_VALIDATE','LEDGER_READ','DASHBOARD_READ','PENALTY_MANAGE','PENALTY_VALIDATE','EXPENSE_MANAGE','EXPENSE_VALIDATE','LOAN_MANAGE','LOAN_VALIDATE'],TREASURER:['MEMBER_READ','TONTINE_READ','PAYMENT_RECORD','PAYMENT_CONFIRM','PAYOUT_MANAGE','LEDGER_READ','DASHBOARD_READ','PENALTY_MANAGE','EXPENSE_MANAGE','LOAN_MANAGE'],SECRETARY:['MEMBER_READ','MEMBER_WRITE','TONTINE_READ','DASHBOARD_READ'],COLLECTOR:['MEMBER_READ','TONTINE_READ','PAYMENT_RECORD'],ORG_ADMIN:[],PLATFORM_ADMIN:[],MEMBER:[]}
const requirements:Partial<Record<Permission,Permission[]>>={
  MEMBER_WRITE:['MEMBER_READ'],TONTINE_WRITE:['TONTINE_READ'],PAYMENT_RECORD:['TONTINE_READ'],
  PAYOUT_MANAGE:['TONTINE_READ','TONTINE_WRITE'],PAYOUT_VALIDATE:['TONTINE_READ'],
  PAYMENT_CONFIRM:['LEDGER_READ','TONTINE_READ'],
}
const permissionLabels=new Map(groups.flatMap(group=>group.items.map(item=>[item.id,item.label] as const)))

export default function RolePermissions(){
  const{session,refreshPermissions}=useAuth();const{t}=useLanguage();const[configs,setConfigs]=useState<Config[]>([]);const[loading,setLoading]=useState(true);const[busy,setBusy]=useState(false);const[error,setError]=useState('');const[notice,setNotice]=useState('')
  async function load(){setLoading(true);try{setConfigs(await api<Config[]>('/v1/role-permissions',{},session?.token));setError('')}catch(e){setError(e instanceof Error?e.message:t('permissions.loadFailed'))}finally{setLoading(false)}}
  useEffect(()=>{load()},[session?.token])
  function setPermission(role:Role,permission:Permission,enabled:boolean){
    setNotice('');setError('')
    setConfigs(current=>current.map(c=>c.role!==role?c:{...c,permissions:enabled?[...new Set([...c.permissions,permission])]:c.permissions.filter(p=>p!==permission)}))
  }
  function toggle(role:Role,permission:Permission){setPermission(role,permission,!configs.find(c=>c.role===role)?.permissions.includes(permission))}
  function reset(){setConfigs(current=>current.map(c=>({...c,permissions:[...defaults[c.role]]})))}
  async function save(){setBusy(true);setError('');setNotice('');try{setConfigs(await api<Config[]>('/v1/role-permissions',{method:'POST',body:JSON.stringify(configs)},session?.token));await refreshPermissions();setNotice(t('permissions.saved'))}catch(e){setError(e instanceof Error?e.message:t('permissions.saveFailed'))}finally{setBusy(false)}}
  const missing=configs.flatMap(config=>config.permissions.flatMap(permission=>
    (requirements[permission]??[]).filter(required=>!config.permissions.includes(required))
      .map(required=>({role:config.role,permission,required}))))
  return <div>
    <p className="text-body-secondary">{t('permissions.intro')}</p>
    {error&&<div className="alert alert-danger py-2" role="alert">{error}</div>}{notice&&<div className="alert alert-success py-2" role="status">{notice}</div>}
    {loading?<div className="text-body-secondary">{t('security.loading')}</div>:<>
      {missing.length>0&&<div className="alert alert-warning" role="status"><strong>{t('permissions.requires')}</strong><ul className="mb-0">{missing.map(({role,permission,required})=><li className="mb-2" key={`${role}-${permission}-${required}`}>
        {t(roleLabels[role])} · {t(permissionLabels.get(permission)!)} → {t(permissionLabels.get(required)!)}
        <div className="d-flex flex-wrap gap-2 mt-1">
          <button type="button" className="btn btn-sm btn-outline-dark" onClick={()=>setPermission(role,required,true)}>{t('permissions.addRequired')}</button>
          <button type="button" className="btn btn-sm btn-outline-dark" onClick={()=>setPermission(role,permission,false)}>{t('permissions.removePermission')}</button>
        </div>
      </li>)}</ul></div>}
      {groups.map(group=><section className="card border-0 shadow-sm mb-3" key={group.title}><div className="card-header bg-white fw-semibold">{t(group.title)}</div><div className="table-responsive"><table className="table align-middle mb-0"><thead className="table-light"><tr><th>{t('permissions.permission')}</th>{roles.map(r=><th key={r}>{t(roleLabels[r])}</th>)}</tr></thead><tbody>{group.items.map(item=><tr key={item.id}><th scope="row" className="fw-normal">{t(item.label)}</th>{roles.map(role=>{const config=configs.find(c=>c.role===role);return <td key={role}><input className="form-check-input" type="checkbox" aria-label={`${t(item.label)} — ${t(roleLabels[role])}`} checked={!!config?.permissions.includes(item.id)} onChange={()=>toggle(role,item.id)}/></td>})}</tr>)}</tbody></table></div></section>)}
      <div className="d-flex justify-content-end gap-2"><button className="btn btn-outline-secondary" onClick={reset}>{t('permissions.reset')}</button><button className="btn btn-primary" onClick={save} disabled={busy||configs.length!==roles.length||missing.length>0}>{busy?t('permissions.saving'):t('permissions.save')}</button></div>
    </>}
  </div>
}
