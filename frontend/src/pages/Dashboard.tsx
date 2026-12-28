import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { api, fcfa } from '../lib/api'
import { hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

interface Summary {
  membersTotal: number
  membersActive: number
  tontinesActive: number
  tontinesTotal: number
  expectedXof: number
  collectedXof: number
  overdueXof: number
  inflowXof: number
  outflowXof: number
  balanceXof: number
  penaltiesAssessedXof: number
  penaltiesCollectedXof: number
  penaltiesOutstandingXof: number
  monthlyCollections: { month: string; collectedXof: number }[]
  tontinePerformance: { tontineId: string; name: string; expectedXof: number; collectedXof: number; overdueXof: number }[]
}

function Metric({ icon, label, value, detail, tone = '' }: { icon: string; label: string; value: string; detail: string; tone?: string }) {
  return <article className={`mb-metric ${tone}`}><div className="mb-metric-top"><span>{label}</span><i className={`bi ${icon}`} aria-hidden="true" /></div><strong>{value}</strong><small>{detail}</small></article>
}

export default function Dashboard() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const [data, setData] = useState<Summary | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api<Summary>('/v1/dashboard/summary', {}, session?.token)
      .then(setData)
      .catch((reason: Error) => setError(reason.message))
  }, [session?.token])

  const monthlyChart = useMemo(() => {
    if (!data) return []
    const values = new Map(data.monthlyCollections.map((item) => [item.month, item.collectedXof]))
    return Array.from({ length: 6 }, (_, index) => {
      const date = new Date()
      date.setDate(1)
      date.setMonth(date.getMonth() - (5 - index))
      const month = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
      return { month, label: new Date(date.getFullYear(), date.getMonth(), 1).toLocaleDateString(language === 'wo' ? 'wo-SN' : 'fr-FR', { month: 'short' }), amount: values.get(month) ?? 0 }
    })
  }, [data, language])

  if (error) return <div role="alert" className="alert alert-danger">{error}</div>
  if (!data) return <div className="mb-loading"><span className="spinner-border spinner-border-sm" aria-hidden="true" />{t('dashboard.loading')}</div>

  const collectionRate = data.expectedXof > 0 ? Math.min(100, Math.round(data.collectedXof / data.expectedXof * 100)) : 0
  const quickActions = [
    hasPermission(session, 'PAYMENT_RECORD') && { href: '/cotisations', icon: 'bi-plus-circle', label: t('dashboard.recordContribution'), primary: true },
    hasPermission(session, 'MEMBER_WRITE') && { href: '/membres', icon: 'bi-person-plus', label: t('dashboard.addMember') },
    hasPermission(session, 'TONTINE_READ') && { href: '/tontines', icon: 'bi-arrow-right', label: t('dashboard.viewTontines') },
  ].filter((item): item is { href: string; icon: string; label: string; primary?: boolean } => Boolean(item))

  return <div className="mb-dashboard">
    <section className="mb-welcome-row">
      <div><p className="mb-eyebrow">{t('dashboard.welcome')}{session?.fullName ? `, ${session.fullName.split(' ')[0]}` : ''}</p><p className="mb-welcome-copy">{t('dashboard.weekFocus')}</p></div>
      {quickActions.length > 0 && <div className="mb-quick-actions" aria-label={t('dashboard.quickActions')}>
        {quickActions.map((action) => <Link key={action.href} className={`btn ${action.primary ? 'btn-primary' : 'btn-outline-secondary'} mb-action`} to={action.href}><i className={`bi ${action.icon}`} aria-hidden="true" />{action.label}</Link>)}
      </div>}
    </section>

    <section className="mb-metrics" aria-label={t('dashboard.financialStatus')}>
      <Metric icon="bi-safe2" label={t('dashboard.cashBalance')} value={fcfa(data.balanceXof)} detail={`${t('dashboard.incomeShort')} ${fcfa(data.inflowXof)} · ${t('dashboard.outflowShort')} ${fcfa(data.outflowXof)}`} tone="mb-metric-featured" />
      <Metric icon="bi-people" label={t('dashboard.activeMembers')} value={new Intl.NumberFormat(language === 'wo' ? 'wo-SN' : 'fr-FR').format(data.membersActive)} detail={`${t('dashboard.of')} ${data.membersTotal} ${t('dashboard.membersActiveShort')}`} />
      <Metric icon="bi-arrow-repeat" label={t('dashboard.activeTontines')} value={new Intl.NumberFormat(language === 'wo' ? 'wo-SN' : 'fr-FR').format(data.tontinesActive)} detail={`${t('dashboard.of')} ${data.tontinesTotal} ${t('dashboard.tontinesActiveShort')}`} />
      <Metric icon="bi-exclamation-circle" label={t('dashboard.needsAttention')} value={fcfa(data.overdueXof)} detail={t('dashboard.overdueAmount')} tone={data.overdueXof > 0 ? 'mb-metric-attention' : ''} />
    </section>

    <section className="mb-dashboard-grid">
      <article className="mb-panel mb-collection-panel">
        <div className="mb-panel-heading"><div><h2>{t('dashboard.collectionProgress')}</h2><p>{t('dashboard.collectedOfExpected')}</p></div><span className="mb-rate">{collectionRate} %</span></div>
        <div className="progress mb-collection-progress" role="progressbar" aria-label={t('dashboard.collectionProgress')} aria-valuenow={collectionRate} aria-valuemin={0} aria-valuemax={100}><div className="progress-bar" style={{ width: `${collectionRate}%` }} /></div>
        <div className="mb-collection-amounts"><strong>{fcfa(data.collectedXof)}</strong><span>{t('dashboard.expected')}: {fcfa(data.expectedXof)}</span></div>
      </article>

      <article className="mb-panel mb-chart-panel">
        <div className="mb-panel-heading"><div><h2>{t('dashboard.financialOverview')}</h2><p>{t('dashboard.monthlyCollections')}</p></div><i className="bi bi-bar-chart-line" aria-hidden="true" /></div>
        <div className="mb-chart"><ResponsiveContainer width="100%" height="100%"><BarChart data={monthlyChart} margin={{ top: 8, right: 8, left: -16, bottom: 0 }}>
          <CartesianGrid stroke="var(--bs-border-color)" strokeDasharray="4 4" vertical={false} />
          <XAxis dataKey="label" axisLine={false} tickLine={false} tick={{ fill: 'var(--bs-secondary-color)', fontSize: 12 }} />
          <YAxis axisLine={false} tickLine={false} tick={{ fill: 'var(--bs-secondary-color)', fontSize: 11 }} tickFormatter={(value: number) => value >= 1_000_000 ? `${value / 1_000_000} M` : value >= 1000 ? `${value / 1000} k` : String(value)} />
          <Tooltip formatter={(value: number) => fcfa(value)} labelFormatter={(_, items) => items?.[0]?.payload?.month ?? ''} />
          <Bar dataKey="amount" name={t('dashboard.collected')} fill="var(--mb-primary)" radius={[7, 7, 0, 0]} maxBarSize={38} />
        </BarChart></ResponsiveContainer></div>
      </article>

      <article className="mb-panel mb-performance-panel">
        <div className="mb-panel-heading"><div><h2>{t('dashboard.recentActivity')}</h2><p>{t('dashboard.tontinePerformance')}</p></div><Link className="mb-panel-link" to="/tontines">{t('dashboard.viewAll')} <i className="bi bi-arrow-up-right" aria-hidden="true" /></Link></div>
        {data.tontinePerformance.length === 0 ? <p className="mb-empty">{t('dashboard.noTontines')}</p> : <div className="mb-tontine-list">{data.tontinePerformance.slice(0, 5).map((tontine) => {
          const rate = tontine.expectedXof > 0 ? Math.min(100, Math.round(tontine.collectedXof / tontine.expectedXof * 100)) : 0
          return <div className="mb-tontine-row" key={tontine.tontineId}>
            <div className="mb-tontine-name"><strong>{tontine.name}</strong><span>{fcfa(tontine.collectedXof)} / {fcfa(tontine.expectedXof)}</span></div>
            <div className="d-flex align-items-center gap-3"><div className="progress mb-mini-progress" role="progressbar" aria-label={`${tontine.name}: ${rate} %`} aria-valuenow={rate} aria-valuemin={0} aria-valuemax={100}><div className="progress-bar" style={{ width: `${rate}%` }} /></div><span className="mb-mini-rate">{rate}%</span></div>
            {tontine.overdueXof > 0 && <small className="mb-overdue-label">{t('dashboard.overdue')}: {fcfa(tontine.overdueXof)}</small>}
          </div>
        })}</div>}
      </article>
    </section>
  </div>
}
