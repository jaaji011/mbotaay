import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

interface Plan { code: string; name: string; billingPeriod: string; priceXof: number }
interface Invoice {
  id: string; invoiceNumber: string; planCode: string; planName: string; billingPeriod: string
  amountXof: number; status: 'DUE' | 'PAID' | 'VOID'; dueAt: string; periodStartsAt: string
  periodEndsAt: string; paymentReference: string | null; issuedAt: string; paidAt: string | null
}
interface Billing { subscriptionActive: boolean; plans: Plan[]; invoices: Invoice[]; wavePaymentEnabled: boolean }

const amount = (n: number, locale: string) => `${new Intl.NumberFormat(locale).format(n)} FCFA`
const date = (s: string, locale: string) => new Date(s).toLocaleDateString(locale, { year: 'numeric', month: 'short', day: 'numeric' })
const period = (value: string, t: (key: import('../lib/i18n').TranslationKey) => string) =>
  value === 'MONTHLY' ? t('billing.period.monthly') : value === 'YEARLY' ? t('billing.period.yearly') : value

export default function SubscriptionBillingPanel() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const [billing, setBilling] = useState<Billing | null>(null)
  const [planCode, setPlanCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [payingInvoiceId, setPayingInvoiceId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    setError(null)
    api<Billing>('/v1/billing/invoices', {}, session?.token)
      .then(value => { setBilling(value); setPlanCode(current => current || value.plans[0]?.code || '') })
      .catch((e: Error) => setError(e.message))
  }, [session?.token])
  useEffect(() => { load() }, [load])

  async function requestInvoice() {
    if (!planCode) return
    setBusy(true); setError(null); setNotice(null)
    try {
      await api<Invoice>('/v1/billing/invoices', { method: 'POST', body: JSON.stringify({ planCode }) }, session?.token)
      setNotice(t('billing.invoiceIssued'))
      load()
    } catch (e) { setError(e instanceof Error ? e.message : t('billing.issueError')) }
    finally { setBusy(false) }
  }

  async function payWithWave(invoiceId: string) {
    setPayingInvoiceId(invoiceId); setError(null)
    try {
      const checkout = await api<{ launchUrl: string }>(`/v1/billing/invoices/${invoiceId}/wave-checkout`, {
        method: 'POST',
      }, session?.token)
      // Naviguer directement vers Wave permet au navigateur de lancer l'application Wave sur mobile.
      window.location.assign(checkout.launchUrl)
    } catch (e) {
      setError(e instanceof Error ? e.message : t('billing.waveError'))
      setPayingInvoiceId(null)
    }
  }

  return <section className="card border-0 shadow-sm" style={{ maxWidth: 720 }}>
    <div className="card-body">
      <h2 className="h6 mb-1">{t('billing.accountTitle')}</h2>
      {billing && <p className={`small ${billing.subscriptionActive ? 'text-success' : 'text-danger'}`}>
        {billing.subscriptionActive ? t('billing.active') : t('billing.expired')}
      </p>}
      <p className="small text-body-secondary">{t('billing.accountIntro')}</p>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      {notice && <div role="status" className="alert alert-success py-2">{notice}</div>}
      {billing && <div className="input-group mb-3">
        <select className="form-select" aria-label={t('billing.choosePlan')} value={planCode} onChange={e => setPlanCode(e.target.value)}>
          {billing.plans.map(plan => <option key={plan.code} value={plan.code}>{plan.name} · {period(plan.billingPeriod, t)} · {amount(plan.priceXof, locale)}</option>)}
        </select>
        <button className="btn btn-primary" disabled={busy || !planCode || billing.invoices.some(i => i.status === 'DUE')} onClick={() => void requestInvoice()}>
          {busy ? t('billing.issuing') : t('billing.issue')}
        </button>
      </div>}
      {!billing && !error && <div className="small text-body-secondary">{t('billing.loading')}</div>}
      {billing && <div className="table-responsive"><table className="table table-sm align-middle mb-0">
        <thead><tr><th>{t('billing.invoice')}</th><th>{t('billing.plan')}</th><th>{t('billing.amount')}</th><th>{t('billing.due')}</th><th>{t('billing.state')}</th><th>{t('billing.payment')}</th></tr></thead>
        <tbody>{billing.invoices.map(i => <tr key={i.id}>
          <td>{i.invoiceNumber}</td><td>{i.planName}<div className="small text-body-secondary">{date(i.periodStartsAt, locale)} – {date(i.periodEndsAt, locale)}</div></td>
          <td>{amount(i.amountXof, locale)}</td><td>{date(i.dueAt, locale)}</td>
          <td><span className={`badge text-bg-${i.status === 'PAID' ? 'success' : i.status === 'DUE' ? 'warning' : 'secondary'}`}>{i.status === 'PAID' ? t('billing.paid') : i.status === 'DUE' ? t('billing.toPay') : t('billing.void')}</span>
            {i.paymentReference && <div className="small text-body-secondary">{t('billing.referenceShort')} {i.paymentReference}</div>}</td>
          <td>{i.status === 'DUE' && billing.wavePaymentEnabled && <button className="btn btn-sm btn-outline-primary" disabled={busy || payingInvoiceId !== null}
            onClick={() => void payWithWave(i.id)}>{payingInvoiceId === i.id ? t('billing.openingWave') : t('billing.payWave')}</button>}</td>
        </tr>)}
          {billing.invoices.length === 0 && <tr><td colSpan={6} className="text-center text-body-secondary">{t('billing.noInvoices')}</td></tr>}
        </tbody>
      </table></div>}
    </div>
  </section>
}
