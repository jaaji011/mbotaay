import { useLanguage } from '../lib/i18n'

interface Props {
  page: number // 0-indexé
  size: number
  total: number
  onPage: (p: number) => void
}

export default function Pagination({ page, size, total, onPage }: Props) {
  const { t } = useLanguage()
  const pages = Math.max(1, Math.ceil(total / size))
  const from = total === 0 ? 0 : page * size + 1
  const to = Math.min(total, (page + 1) * size)

  // fenêtre de 5 pages autour de la page courante
  const start = Math.max(0, Math.min(page - 2, pages - 5))
  const nums = Array.from({ length: Math.min(5, pages) }, (_, i) => start + i)

  return (
    <div className="d-flex flex-wrap justify-content-between align-items-center gap-2">
      <span className="small text-body-secondary">{total === 0 ? t('pagination.noResults') : `${from}–${to} ${t('pagination.of')} ${total}`}</span>
      <nav aria-label={t('pagination.nav')}>
        <ul className="pagination pagination-sm mb-0">
          <li className={`page-item ${page === 0 ? 'disabled' : ''}`}>
            <button className="page-link" onClick={() => onPage(page - 1)} aria-label={t('pagination.previous')}>&laquo;</button>
          </li>
          {nums.map((n) => (
            <li key={n} className={`page-item ${n === page ? 'active' : ''}`}>
              <button className="page-link" onClick={() => onPage(n)}>{n + 1}</button>
            </li>
          ))}
          <li className={`page-item ${page >= pages - 1 ? 'disabled' : ''}`}>
            <button className="page-link" onClick={() => onPage(page + 1)} aria-label={t('pagination.next')}>&raquo;</button>
          </li>
        </ul>
      </nav>
    </div>
  )
}
