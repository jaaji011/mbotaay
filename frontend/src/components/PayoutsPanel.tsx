import { useEffect, useState } from 'react'
import { api, fcfa, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import {
  ACTION_ICON, ENDPOINT, NEEDS_REASON, PAYOUT_BADGE,
  type Payout, type PayoutAction,
} from '../lib/payouts'
import ConfirmModal from './ConfirmModal'
import ReasonModal from './ReasonModal'
import { useLanguage, type TranslationKey } from '../lib/i18n'

interface Props {
  tontineId: string
  active: boolean
  onChanged: (message: string) => void
}

const CONFIRM: Partial<Record<PayoutAction, TranslationKey>> = {
  SUBMIT: 'payouts.confirm.submit', VALIDATE: 'payouts.confirm.validate', PAY: 'payouts.confirm.pay',
}
const STATUS_TEXT: Record<Payout['status'], TranslationKey> = {
  PLANNED: 'payouts.plannedStatus', PENDING_VALIDATION: 'payouts.pendingStatus', VALIDATED: 'payouts.validatedStatus',
  PAID: 'payouts.paidStatus', CANCELLED: 'payouts.cancelledStatus',
}
const ACTION_TEXT: Record<PayoutAction, TranslationKey> = {
  SUBMIT: 'payouts.submit', VALIDATE: 'payouts.validate', PAY: 'payouts.pay', CANCEL: 'payouts.cancel', REVERSE: 'payouts.reverse',
}

export default function PayoutsPanel({ tontineId, active, onChanged }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [list, setList] = useState<Payout[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [reload, setReload] = useState(0)
  const [pending, setPending] = useState<{ payout: Payout; action: PayoutAction } | null>(null)
  const [accountType, setAccountType] = useState<'CASH'|'BANK'|'MOBILE_MONEY'>('CASH')
  const canPlan = hasPermission(session,'TONTINE_WRITE')

  useEffect(() => {
    let cancelled = false
    api<Payout[]>(`/v1/tontines/${tontineId}/payouts`, {}, session?.token)
      .then((l) => { if (!cancelled) { setList(l); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [tontineId, reload, session?.token])

  async function plan() {
    setBusy(true)
    setError(null)
    try {
      const created = await api<Payout[]>(`/v1/tontines/${tontineId}/payouts/plan`, { method: 'POST' }, session?.token)
      setReload((n) => n + 1)
      onChanged(`${created.length} ${t('payouts.planned')}`)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  async function perform(p: Payout, action: PayoutAction, reason?: string) {
    const query = action === 'PAY' ? `?accountType=${accountType}` : ''
    await api<Payout>(
      `/v1/tontines/payouts/${p.id}/${ENDPOINT[action]}${query}`,
      { method: 'POST', body: NEEDS_REASON.includes(action) ? JSON.stringify({ reason }) : undefined },
      session?.token,
    )
    setPending(null)
    setReload((n) => n + 1)
    onChanged(`${t('payouts.tour')} ${p.cycleNo} : « ${t(ACTION_TEXT[action])} » ${t('payouts.actionDone')}`)
  }

  return (
    <div>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      <div className="d-flex flex-wrap gap-2 justify-content-between align-items-center mb-3">
        <p className="mb-0 text-body-secondary small">
          {t('payouts.flow')}
        </p>
        {canPlan && active && (
          <button className="btn btn-primary btn-sm" onClick={plan} disabled={busy}>
            <i className="bi bi-calendar-plus me-1" />{t('payouts.plan')}
          </button>
        )}
      </div>

      <div className="table-responsive">
        <table className="table align-middle">
          <thead className="table-light">
            <tr>
              <th>{t('payouts.cycle')}</th><th>{t('payouts.beneficiary')}</th><th>{t('payouts.amount')}</th><th>{t('payouts.status')}</th>
              <th className="d-none d-lg-table-cell">{t('payouts.createdBy')}</th><th className="d-none d-lg-table-cell">{t('payouts.validatedBy')}</th>
              <th className="text-end">{t('payouts.actions')}</th>
            </tr>
          </thead>
          <tbody>
            {list?.map((p) => (
              <tr key={p.id}>
                <td>{p.cycleNo}</td>
                <td className="fw-medium">{p.beneficiaryName}</td>
                <td>{fcfa(p.distributedXof ?? p.expectedXof)}</td>
                <td><span className={`badge text-bg-${PAYOUT_BADGE[p.status]}`}>{t(STATUS_TEXT[p.status])}</span></td>
                <td className="d-none d-lg-table-cell">{p.createdByName}</td>
                <td className="d-none d-lg-table-cell">{p.validatedByName ?? <span className="text-body-secondary">—</span>}</td>
                <td className="text-end text-nowrap">
                  {p.actions.map((a) => (
                    <button key={a} className={`btn btn-sm ms-1 ${a === 'CANCEL' || a === 'REVERSE' ? 'btn-outline-danger' : 'btn-outline-primary'}`}
                      onClick={() => setPending({ payout: p, action: a })} aria-label={`${t(ACTION_TEXT[a])} ${t('payouts.tour')} ${p.cycleNo}`}>
                      <i className={`bi ${ACTION_ICON[a]} me-1`} />{t(ACTION_TEXT[a])}
                    </button>
                  ))}
                  {p.status === 'PENDING_VALIDATION' && !p.actions.includes('VALIDATE') && (
                    <span className="small text-body-secondary ms-2">{t('payouts.pendingOther')}</span>
                  )}
                </td>
              </tr>
            ))}
            {list && list.length === 0 && (
              <tr><td colSpan={7} className="text-center text-body-secondary py-4">
                {t('payouts.empty')}
              </td></tr>
            )}
            {!list && !error && <tr><td colSpan={7} className="text-center text-body-secondary py-4">{t('payouts.loading')}</td></tr>}
          </tbody>
        </table>
      </div>

      {pending && NEEDS_REASON.includes(pending.action) && (
        <ReasonModal
          title={`${t(ACTION_TEXT[pending.action])} — ${t('payouts.tour')} ${pending.payout.cycleNo}`}
          intro={pending.action === 'REVERSE'
            ? `${t('payouts.reverseIntro')} ${fcfa(pending.payout.distributedXof ?? 0)} ${t('payouts.reverseIntroEnd')}`
            : `${t('payouts.cancelIntro')} ${pending.payout.beneficiaryName} ${t('payouts.cancelIntroEnd')}`}
          confirmLabel={t(ACTION_TEXT[pending.action])}
          danger
          onClose={() => setPending(null)}
          onConfirm={(reason) => perform(pending.payout, pending.action, reason)}
        />
      )}
      {pending && !NEEDS_REASON.includes(pending.action) && (
        <ConfirmModal
          title={`${t(ACTION_TEXT[pending.action])} — ${t('payouts.tour')} ${pending.payout.cycleNo}`}
          text={`${pending.payout.beneficiaryName} · ${fcfa(pending.payout.expectedXof)}. ${CONFIRM[pending.action] ? t(CONFIRM[pending.action]!) : ''}`}
          confirmLabel={t(ACTION_TEXT[pending.action])}
          onClose={() => setPending(null)}
          onConfirm={() => perform(pending.payout, pending.action)}>
          {pending.action==='PAY'&&<><label className="form-label" htmlFor="payout-account">{t('payouts.account')}</label><select id="payout-account" className="form-select" value={accountType} onChange={e=>setAccountType(e.target.value as 'CASH'|'BANK'|'MOBILE_MONEY')}><option value="CASH">{t('payouts.cash')}</option><option value="BANK">{t('payouts.bank')}</option><option value="MOBILE_MONEY">{t('payouts.mobileMoney')}</option></select></>}
        </ConfirmModal>
      )}
    </div>
  )
}
