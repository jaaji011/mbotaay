import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import PlatformBillingPanel from '../components/PlatformBillingPanel'
import { useLanguage, type TranslationKey } from '../lib/i18n'

interface Summary {
  organizations: number
  activeOrganizations: number
  suspendedOrganizations: number
  trialSubscriptions: number
  activeSubscriptions: number
  expiredSubscriptions: number
  expiringWithinSevenDays: number
}

interface OrganizationSubscription {
  organizationId: string
  name: string
  slug: string
  organizationStatus: string
  country: string
  createdAt: string
  subscriptionStatus: string | null
  planCode: string | null
  planName: string | null
  priceXof: number
  maxMembers: number | null
  maxTontines: number | null
  subscriptionEndsAt: string | null
}

interface DashboardData { summary: Summary; recentOrganizations: OrganizationSubscription[] }
interface Plan {
  id: string
  code: string
  name: string
  billingPeriod: string
  priceXof: number
  maxMembers: number | null
  maxTontines: number | null
  active: boolean
}

const number = (n: number, locale: string) => new Intl.NumberFormat(locale).format(n)
const date = (value: string | null, locale: string) => value
  ? new Date(value).toLocaleDateString(locale, { year: 'numeric', month: 'short', day: 'numeric' })
  : '—'
const money = (value: number, locale: string) => `${number(value, locale)} FCFA`
const planLimit = (value: number | null, locale: string, t: (key: TranslationKey) => string) => value === null ? t('platform.unlimited') : number(value, locale)
const period = (value: string, t: (key: TranslationKey) => string) =>
  value === 'MONTHLY' ? t('billing.period.monthly') : value === 'YEARLY' ? t('billing.period.yearly') : value

function Stat({ title, value, detail, icon, locale, tone = 'primary' }: { title: string; value: number; detail?: string; icon: string; locale: string; tone?: string }) {
  return <div className="col-12 col-sm-6 col-xl-3">
    <div className="card border-0 shadow-sm h-100"><div className="card-body d-flex align-items-center gap-3">
      <span className={`rounded-3 bg-${tone}-subtle text-${tone} p-3`}><i className={`bi ${icon} fs-5`} /></span>
      <div><div className="small text-body-secondary">{title}</div><div className="fs-4 fw-semibold">{number(value, locale)}</div>{detail && <div className="small text-body-secondary">{detail}</div>}</div>
    </div></div>
  </div>
}

function subscriptionBadge(status: string | null, t: (key: TranslationKey) => string) {
  const style: Record<string, string> = { TRIAL: 'info', ACTIVE: 'success', EXPIRED: 'danger', SUSPENDED: 'warning', CANCELLED: 'secondary', SCHEDULED: 'primary' }
  const label: Record<string, TranslationKey> = { TRIAL: 'platform.trial', ACTIVE: 'platform.active', EXPIRED: 'platform.expired', SUSPENDED: 'platform.suspended', CANCELLED: 'platform.cancelled', SCHEDULED: 'platform.scheduled' }
  const key = label[status ?? '']
  return <span className={`badge text-bg-${style[status ?? ''] ?? 'secondary'}`}>{key ? t(key) : t('platform.noSubscription')}</span>
}

function PlanCatalog({ token }: { token?: string }) {
  const { t } = useLanguage()
  const [plans, setPlans] = useState<Plan[] | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    api<Plan[]>('/v1/platform/plans', {}, token)
      .then(setPlans)
      .catch((e: Error) => setError(e.message))
  }, [token])
  useEffect(() => { load() }, [load])

  function edit(id: string, patch: Partial<Plan>) {
    setPlans(current => current?.map(plan => plan.id === id ? { ...plan, ...patch } : plan) ?? null)
    setNotice(null)
  }

  async function save(plan: Plan) {
    setBusyId(plan.id); setError(null); setNotice(null)
    try {
      const updated = await api<Plan>(`/v1/platform/plans/${plan.id}`, {
        method: 'PUT', body: JSON.stringify({ name: plan.name, priceXof: plan.priceXof,
          maxMembers: plan.maxMembers, maxTontines: plan.maxTontines, active: plan.active }),
      }, token)
      setPlans(current => current?.map(item => item.id === updated.id ? updated : item) ?? null)
      setNotice(`${t('platform.savedBefore')} ${updated.name} ${t('platform.savedAfter')}`)
    } catch (e) { setError(e instanceof Error ? e.message : t('permissions.saveFailed')) }
    finally { setBusyId(null) }
  }

  return <div className="card border-0 shadow-sm">
    <div className="card-header bg-transparent">
      <h2 className="h6 mb-1">{t('platform.catalog')}</h2>
      <p className="small text-body-secondary mb-0">{t('platform.catalogIntro')}</p>
    </div>
    {error && <div role="alert" className="alert alert-danger py-2 m-3 mb-0">{error}</div>}
    {notice && <div role="status" className="alert alert-success py-2 m-3 mb-0">{notice}</div>}
    {!plans && !error ? <div className="p-3 text-body-secondary">{t('platform.plansLoading')}</div> : plans && <div className="table-responsive">
      <table className="table table-sm align-middle mb-0">
        <thead className="table-light"><tr><th>{t('platform.plan')}</th><th>{t('platform.period')}</th><th>{t('platform.price')}</th><th>{t('platform.maxMembers')}</th><th>{t('platform.maxTontines')}</th><th>{t('platform.catalogActive')}</th><th /></tr></thead>
        <tbody>{plans.map(plan => <tr key={plan.id}>
          <td><input className="form-control form-control-sm" aria-label={`${t('platform.planName')} ${plan.code}`} maxLength={100} value={plan.name} onChange={e => edit(plan.id, { name: e.target.value })} /><div className="small text-body-secondary">{plan.code}</div></td>
          <td>{period(plan.billingPeriod, t)}</td>
          <td><input className="form-control form-control-sm" style={{ minWidth: 120 }} aria-label={`${t('platform.price')} ${plan.code}`} type="number" min="0" step="1" value={plan.priceXof} onChange={e => edit(plan.id, { priceXof: Number(e.target.value) })} /></td>
          <td><input className="form-control form-control-sm" style={{ minWidth: 110 }} aria-label={`${t('platform.memberLimit')} ${plan.code}`} type="number" min="0" step="1" placeholder={t('platform.unlimited')} value={plan.maxMembers ?? ''} onChange={e => edit(plan.id, { maxMembers: e.target.value === '' ? null : Number(e.target.value) })} /></td>
          <td><input className="form-control form-control-sm" style={{ minWidth: 110 }} aria-label={`${t('platform.tontineLimit')} ${plan.code}`} type="number" min="0" step="1" placeholder={t('platform.unlimited')} value={plan.maxTontines ?? ''} onChange={e => edit(plan.id, { maxTontines: e.target.value === '' ? null : Number(e.target.value) })} /></td>
          <td className="text-center"><input className="form-check-input" type="checkbox" aria-label={`${t('platform.planActive')} ${plan.code}`} checked={plan.active} disabled={plan.code === 'TRIAL'} onChange={e => edit(plan.id, { active: e.target.checked })} /></td>
          <td><button className="btn btn-sm btn-outline-primary text-nowrap" disabled={busyId !== null || !plan.name.trim()} onClick={() => void save(plan)}>{busyId === plan.id ? t('platform.saving') : t('platform.save')}</button></td>
        </tr>)}</tbody>
      </table>
      <div className="small text-body-secondary p-3">{t('platform.trialCannotDisable')}</div>
    </div>}
  </div>
}

export default function PlatformDashboard() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const [data, setData] = useState<DashboardData | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  const load = useCallback(() => {
    setLoading(true)
    api<DashboardData>('/v1/platform/dashboard', {}, session?.token)
      .then((result) => { setData(result); setError(null) })
      .catch((e: Error) => setError(e.message))
      .finally(() => setLoading(false))
  }, [session?.token])

  useEffect(() => { load() }, [load])

  if (loading && !data) return <div className="text-body-secondary" role="status">{t('platform.loading')}</div>
  if (error && !data) return <div role="alert" className="alert alert-danger">{error}<button className="btn btn-sm btn-outline-danger ms-3" onClick={load}>{t('platform.retry')}</button></div>
  if (!data) return null

  const s = data.summary
  return <div className="d-flex flex-column gap-3">
    {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
    <div className="d-flex justify-content-between align-items-center">
      <p className="text-body-secondary mb-0">{t('platform.overview')}</p>
      <button className="btn btn-sm btn-outline-secondary text-nowrap" onClick={load} disabled={loading}><i className="bi bi-arrow-clockwise me-1" />{loading ? t('platform.refreshing') : t('platform.refresh')}</button>
    </div>
    <div className="row g-3">
      <Stat title={t('platform.organizations')} value={s.organizations} detail={`${number(s.activeOrganizations, locale)} ${t('platform.activeCount')} · ${number(s.suspendedOrganizations, locale)} ${t('platform.suspendedCount')}`} icon="bi-buildings" locale={locale} />
      <Stat title={t('platform.trials')} value={s.trialSubscriptions} icon="bi-hourglass-split" tone="info" locale={locale} />
      <Stat title={t('platform.activeSubscriptions')} value={s.activeSubscriptions} detail={`${number(s.expiringWithinSevenDays, locale)} ${t('platform.expiringSoon')}`} icon="bi-patch-check" tone="success" locale={locale} />
      <Stat title={t('platform.expiredSubscriptions')} value={s.expiredSubscriptions} icon="bi-calendar-x" tone="danger" locale={locale} />
    </div>
    <div className="card border-0 shadow-sm">
      <div className="card-header bg-transparent d-flex justify-content-between align-items-center">
        <h2 className="h6 mb-0">{t('platform.recentOrganizations')}</h2><span className="small text-body-secondary">{t('platform.last50')}</span>
      </div>
      <div className="table-responsive">
        <table className="table table-sm table-hover align-middle mb-0">
          <thead className="table-light"><tr><th>{t('billing.organization')}</th><th>{t('platform.state')}</th><th>{t('platform.plan')}</th><th>{t('platform.subscription')}</th><th>{t('platform.end')}</th><th>{t('platform.limits')}</th></tr></thead>
          <tbody>
            {data.recentOrganizations.map((org) => <tr key={org.organizationId}>
              <td><span className="fw-medium">{org.name}</span><div className="small text-body-secondary">{org.slug} · {org.country}</div></td>
              <td><span className={`badge text-bg-${org.organizationStatus === 'ACTIVE' ? 'success' : 'warning'}`}>{org.organizationStatus === 'ACTIVE' ? t('platform.active') : t('platform.suspended')}</span></td>
              <td>{org.planName ?? '—'}{org.planCode && <div className="small text-body-secondary">{org.planCode} · {money(org.priceXof, locale)}</div>}</td>
              <td>{subscriptionBadge(org.subscriptionStatus, t)}</td><td>{date(org.subscriptionEndsAt, locale)}</td>
              <td>{org.planCode ? `${planLimit(org.maxMembers, locale, t)} / ${planLimit(org.maxTontines, locale, t)}` : '—'}</td>
            </tr>)}
            {data.recentOrganizations.length === 0 && <tr><td colSpan={6} className="text-center text-body-secondary py-4">{t('platform.noOrganization')}</td></tr>}
          </tbody>
        </table>
      </div>
    </div>
    <PlanCatalog token={session?.token} />
    <PlatformBillingPanel token={session?.token} onChanged={load} />
    <div className="small text-body-secondary">{t('platform.startupInfo')}</div>
  </div>
}
