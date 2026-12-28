import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useLanguage } from '../lib/i18n'

interface Invoice {
  id: string; organizationId: string; organizationName: string; invoiceNumber: string; planCode: string
  planName: string; billingPeriod: string; amountXof: number; status: 'DUE' | 'PAID' | 'VOID'
  dueAt: string; periodStartsAt: string; periodEndsAt: string; paymentReference: string | null
  issuedAt: string; paidAt: string | null
}
const amount = (n: number, locale: string) => `${new Intl.NumberFormat(locale).format(n)} FCFA`
const date = (s: string, locale: string) => new Date(s).toLocaleDateString(locale, { year: 'numeric', month: 'short', day: 'numeric' })

export default function PlatformBillingPanel({ token, onChanged }: { token?: string; onChanged: () => void }) {
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const [invoices, setInvoices] = useState<Invoice[] | null>(null)
  const [references, setReferences] = useState<Record<string, string>>({})
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const load = useCallback(() => {
    api<Invoice[]>('/v1/platform/billing/invoices', {}, token)
      .then(value => { setInvoices(value); setError(null) })
      .catch((e: Error) => setError(e.message))
  }, [token])
  useEffect(() => { load() }, [load])

  async function recordPayment(invoice: Invoice) {
    const reference = references[invoice.id]?.trim()
    if (!reference) return
    setBusyId(invoice.id); setError(null); setNotice(null)
    try {
      await api<Invoice>(`/v1/platform/billing/invoices/${invoice.id}/payment`, {
        method: 'POST', body: JSON.stringify({ paymentReference: reference }),
      }, token)
      setNotice(`${t('billing.recordedBefore')} ${invoice.invoiceNumber} ${t('billing.recordedAfter')}`)
      load(); onChanged()
    } catch (e) { setError(e instanceof Error ? e.message : t('billing.recordError')) }
    finally { setBusyId(null) }
  }

  return <section className="card border-0 shadow-sm">
    <div className="card-header bg-transparent"><h2 className="h6 mb-0">{t('billing.platformTitle')}</h2>
      <p className="small text-body-secondary mb-0">{t('billing.platformIntro')}</p>
    </div>
    {error && <div role="alert" className="alert alert-danger py-2 m-3 mb-0">{error}</div>}
    {notice && <div role="status" className="alert alert-success py-2 m-3 mb-0">{notice}</div>}
    {!invoices && !error ? <div className="p-3 text-body-secondary">{t('billing.loading')}</div> : invoices && <div className="table-responsive">
      <table className="table table-sm align-middle mb-0">
        <thead className="table-light"><tr><th>{t('billing.organization')}</th><th>{t('billing.invoice')}</th><th>{t('billing.plan')}</th><th>{t('billing.amount')}</th><th>{t('billing.due')}</th><th>{t('billing.payment')}</th></tr></thead>
        <tbody>{invoices.map(invoice => <tr key={invoice.id}>
          <td>{invoice.organizationName}</td><td>{invoice.invoiceNumber}</td>
          <td>{invoice.planName}<div className="small text-body-secondary">{date(invoice.periodStartsAt, locale)} – {date(invoice.periodEndsAt, locale)}</div></td>
          <td>{amount(invoice.amountXof, locale)}</td><td>{date(invoice.dueAt, locale)}</td>
          <td>{invoice.status === 'DUE' ? <div className="input-group input-group-sm" style={{ minWidth: 230 }}>
            <input className="form-control" maxLength={200} aria-label={`${t('billing.paymentReference')} ${invoice.invoiceNumber}`}
              placeholder={t('billing.verifiedReference')} value={references[invoice.id] ?? ''}
              onChange={e => setReferences(current => ({ ...current, [invoice.id]: e.target.value }))} />
            <button className="btn btn-outline-primary" disabled={!references[invoice.id]?.trim() || busyId !== null}
              onClick={() => void recordPayment(invoice)}>{busyId === invoice.id ? '…' : t('billing.confirm')}</button>
          </div> : <><span className={`badge text-bg-${invoice.status === 'PAID' ? 'success' : 'secondary'}`}>{invoice.status === 'PAID' ? t('billing.paid') : t('billing.void')}</span>
            {invoice.paymentReference && <div className="small text-body-secondary">{invoice.paymentReference}</div>}</>}</td>
        </tr>)}
          {invoices.length === 0 && <tr><td colSpan={6} className="text-center text-body-secondary py-4">{t('billing.nonePlatform')}</td></tr>}
        </tbody>
      </table>
    </div>}
  </section>
}
