import { useState } from 'react'
import { fcfa } from '../lib/api'
import type { Tontine } from '../lib/tontines'
import { useLanguage } from '../lib/i18n'

// Même calcul que LocalDate.plusMonths : le jour est ajusté si nécessaire,
// toujours à partir de la date de départ.
function monthlyDate(start: string, offset: number): Date {
  const [year, month, day] = start.split('-').map(Number)
  const first = new Date(Date.UTC(year, month - 1 + offset, 1))
  const lastDay = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
  return new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth(), Math.min(day, lastDay)))
}

export default function MonthlyContributionSimulation({ tontine }: { tontine: Tontine }) {
  const { t, language } = useLanguage()
  const [open, setOpen] = useState(false)
  if (tontine.type !== 'FIXED' || tontine.frequency !== 'MONTHLY' || tontine.contributionAmountXof === null) return null
  const amount = tontine.contributionAmountXof
  const monthly = amount * tontine.participants
  const dates = Array.from({ length: 6 }, (_, index) => monthlyDate(tontine.startDate, index))
    .filter(date => !tontine.endDate || date.toISOString().slice(0, 10) <= tontine.endDate)
  const formatDate = (date: Date) => date.toLocaleDateString(language === 'wo' ? 'wo-SN' : 'fr-FR', { timeZone: 'UTC' })

  return <section className="card mb-4">
    <div className="card-body">
      <button type="button" className="btn btn-outline-primary btn-sm" aria-expanded={open} onClick={() => setOpen(!open)}>
        {open ? t('simulation.hide') : t('simulation.show')}
      </button>
      {open && <div className="mt-3">
        <h3 className="h6">{t('simulation.title')}</h3>
        <p className="small text-body-secondary">{t('simulation.assumption')}</p>
        <div className="table-responsive"><table className="table table-sm align-middle">
          <thead className="table-light"><tr><th>{t('installments.cycle')}</th><th>{t('installments.dueDate')}</th>
            <th>{t('simulation.perMember')}</th><th>{t('simulation.expected')}</th><th>{t('simulation.total')}</th></tr></thead>
          <tbody>{dates.map((date, index) => <tr key={date.toISOString()}><td>{index + 1}</td><td>{formatDate(date)}</td>
            <td>{fcfa(amount)}</td><td>{fcfa(monthly)}</td><td>{fcfa(monthly * (index + 1))}</td></tr>)}</tbody>
        </table></div>
        <p className="mb-0 small">{t('simulation.perMember')} · {fcfa(amount * dates.length)} · {t('simulation.total')} · {fcfa(monthly * dates.length)}</p>
      </div>}
    </div>
  </section>
}
