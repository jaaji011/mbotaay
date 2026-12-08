import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import ImportMembersModal from '../components/ImportMembersModal'
import MemberFormModal from '../components/MemberFormModal'
import MemberStatusModal from '../components/MemberStatusModal'
import Pagination from '../components/Pagination'
import { api, hasPermission } from '../lib/api'
import { useAuth } from '../lib/auth'
import { STATUS_BADGE, type Member, type MemberPage, type MemberStats, type MemberStatus } from '../lib/members'
import { useLanguage, type TranslationKey } from '../lib/i18n'

type SortField = 'lastName' | 'memberNumber' | 'joinedOn' | 'status'
const statusKey: Record<MemberStatus, TranslationKey> = { ACTIVE:'member.status.active', SUSPENDED:'member.status.suspended', RESIGNED:'member.status.resigned', EXCLUDED:'member.status.excluded', ARCHIVED:'member.status.archived' }


export default function Members() {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const locale = language === 'wo' ? 'wo-SN' : 'fr-FR'
  const [searchParams] = useSearchParams()
  const canWrite = hasPermission(session,'MEMBER_WRITE')

  const [q, setQ] = useState(() => new URLSearchParams(window.location.search).get('search') ?? '')
  const [debouncedQ, setDebouncedQ] = useState('')
  const [status, setStatus] = useState<MemberStatus | ''>('')
  const [sex, setSex] = useState('')
  const [category, setCategory] = useState('')
  const [size, setSize] = useState(20)
  const [page, setPage] = useState(0)
  const [sort, setSort] = useState<SortField>('lastName')
  const [dir, setDir] = useState<'asc' | 'desc'>('asc')

  const [data, setData] = useState<MemberPage | null>(null)
  const [stats, setStats] = useState<MemberStats | null>(null)
  const [categories, setCategories] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)
  const [reload, setReload] = useState(0)

  const [form, setForm] = useState<{ member: Member | null } | null>(null)
  const [statusFor, setStatusFor] = useState<Member | null>(null)
  const [importing, setImporting] = useState(false)

  useEffect(() => {
    const search = searchParams.get('search') ?? ''
    setQ(search)
    setDebouncedQ(search)
    setPage(0)
  }, [searchParams])

  // Recherche différée ; la pagination ne repart à 0 que si le texte a réellement changé.
  useEffect(() => {
    if (q === debouncedQ) return
    const t = setTimeout(() => { setDebouncedQ(q); setPage(0) }, 300)
    return () => clearTimeout(t)
  }, [q, debouncedQ])

  useEffect(() => {
    const params = new URLSearchParams({ page: String(page), size: String(size), sort, dir })
    if (debouncedQ.trim()) params.set('q', debouncedQ.trim())
    if (status) params.set('status', status)
    if (sex) params.set('sex', sex)
    if (category) params.set('category', category)
    let cancelled = false
    api<MemberPage>(`/v1/members?${params}`, {}, session?.token)
      .then((p) => { if (!cancelled) { setData(p); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [debouncedQ, status, sex, category, size, page, sort, dir, reload, session?.token])

  useEffect(() => {
    api<MemberStats>('/v1/members/stats', {}, session?.token).then(setStats).catch(() => undefined)
    api<string[]>('/v1/members/categories', {}, session?.token).then(setCategories).catch(() => undefined)
  }, [reload, session?.token])

  const refresh = useCallback(() => setReload((n) => n + 1), [])

  function toggleSort(f: SortField) {
    if (sort === f) setDir(dir === 'asc' ? 'desc' : 'asc')
    else { setSort(f); setDir('asc') }
    setPage(0)
  }
  const arrow = (f: SortField) => (sort === f ? (dir === 'asc' ? ' ▲' : ' ▼') : '')

  function pickStatus(s: MemberStatus | '') { setStatus(s); setPage(0) }

  const chip = (s: MemberStatus | '', label: string, count?: number) => (
    <button
      key={s || 'all'}
      className={`btn btn-sm ${status === s ? 'btn-primary' : 'btn-outline-secondary'}`}
      onClick={() => pickStatus(s)}
    >
      {label}{count !== undefined && <span className="ms-1 opacity-75">({count})</span>}
    </button>
  )

  const activeCount = stats ? stats.total - (stats.byStatus.ARCHIVED ?? 0) : undefined
  const hasFilters = !!(q || status || sex || category)

  return (
    <div className="d-flex flex-column gap-3">
      {flash && (
        <div className="alert alert-success d-flex justify-content-between align-items-center py-2 mb-0" role="status">
          <span>{flash}</span>
          <button className="btn-close" aria-label={t('ui.close')} onClick={() => setFlash(null)} />
        </div>
      )}

      <div className="card border-0 shadow-sm">
        <div className="card-header bg-transparent d-flex flex-wrap gap-2 justify-content-between align-items-center">
          <div className="d-flex flex-wrap gap-2">
            {chip('', t('member.all'), activeCount)}
            {(['ACTIVE', 'SUSPENDED', 'RESIGNED', 'EXCLUDED', 'ARCHIVED'] as MemberStatus[]).map((s) => chip(s, t(statusKey[s]), stats?.byStatus[s]))}
          </div>
          {canWrite && (
            <div className="d-flex gap-2">
              <button className="btn btn-outline-primary btn-sm" onClick={() => setImporting(true)}>
                <i className="bi bi-upload me-1" />{t('member.import')}
              </button>
              <button className="btn btn-primary btn-sm" onClick={() => setForm({ member: null })}>
                <i className="bi bi-plus-lg me-1" />{t('member.new')}
              </button>
            </div>
          )}
        </div>

        <div className="card-body border-bottom py-3">
          <div className="row g-2">
            <div className="col-12 col-md-5">
              <div className="input-group">
                <span className="input-group-text"><i className="bi bi-search" /></span>
                <input className="form-control" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('member.searchPlaceholder')} aria-label={t('member.search')} />
              </div>
            </div>
            <div className="col-6 col-md-2">
              <select className="form-select" value={sex} onChange={(e) => { setSex(e.target.value); setPage(0) }} aria-label={t('member.sex')}>
                <option value="">{t('member.allSexes')}</option>
                <option value="F">{t('member.women')}</option>
                <option value="M">{t('member.men')}</option>
              </select>
            </div>
            <div className="col-6 col-md-3">
              <select className="form-select" value={category} onChange={(e) => { setCategory(e.target.value); setPage(0) }} aria-label={t('member.category')}>
                <option value="">{t('member.allCategories')}</option>
                {categories.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
            <div className="col-12 col-md-2 d-flex gap-2">
              <select className="form-select" value={size} onChange={(e) => { setSize(Number(e.target.value)); setPage(0) }} aria-label={t('member.rowsPerPage')}>
                {[10, 20, 50, 100].map((n) => <option key={n} value={n}>{n} {t('member.perPage')}</option>)}
              </select>
              {hasFilters && (
                <button className="btn btn-outline-secondary" title={t('member.clearFilters')} aria-label={t('member.clearFilters')}
                  onClick={() => { setQ(''); setDebouncedQ(''); setStatus(''); setSex(''); setCategory(''); setPage(0) }}>
                  <i className="bi bi-x-lg" />
                </button>
              )}
            </div>
          </div>
        </div>

        {error && <div role="alert" className="alert alert-danger m-3 mb-0">{error}</div>}

        <div className="table-responsive">
          <table className="table table-hover align-middle mb-0">
            <thead className="table-light">
              <tr>
                <th role="button" onClick={() => toggleSort('memberNumber')}>{t('member.number')}{arrow('memberNumber')}</th>
                <th role="button" onClick={() => toggleSort('lastName')}>{t('member.name')}{arrow('lastName')}</th>
                <th>{t('member.phone')}</th>
                <th className="d-none d-md-table-cell">{t('member.category')}</th>
                <th className="d-none d-lg-table-cell" role="button" onClick={() => toggleSort('joinedOn')}>{t('member.joined')}{arrow('joinedOn')}</th>
                <th role="button" onClick={() => toggleSort('status')}>{t('member.status')}{arrow('status')}</th>
                {canWrite && <th className="text-end">{t('member.actions')}</th>}
              </tr>
            </thead>
            <tbody>
              {data?.content.map((m) => (
                <tr key={m.id}>
                  <td className="text-body-secondary">{m.memberNumber}</td>
                  <td>
                    <div className="fw-medium">{m.firstName} {m.lastName}</div>
                    {m.profession && <div className="small text-body-secondary">{m.profession}</div>}
                  </td>
                  <td>{m.phone}</td>
                  <td className="d-none d-md-table-cell">{m.category ?? <span className="text-body-tertiary">—</span>}</td>
                  <td className="d-none d-lg-table-cell">{new Date(m.joinedOn).toLocaleDateString(locale)}</td>
                  <td><span className={`badge text-bg-${STATUS_BADGE[m.status]}`}>{t(statusKey[m.status])}</span></td>
                  {canWrite && (
                    <td className="text-end text-nowrap">
                      {m.status !== 'ARCHIVED' && (
                        <button className="btn btn-sm btn-light me-1" title={t('member.edit')} aria-label={`${t('member.edit')} ${m.firstName} ${m.lastName}`} onClick={() => setForm({ member: m })}>
                          <i className="bi bi-pencil" />
                        </button>
                      )}
                      <button className="btn btn-sm btn-light" title={t('member.changeStatus')} aria-label={`${t('member.changeStatus')} ${m.firstName} ${m.lastName}`} onClick={() => setStatusFor(m)}>
                        <i className={`bi ${m.status === 'ARCHIVED' ? 'bi-arrow-counterclockwise' : 'bi-person-gear'}`} />
                      </button>
                    </td>
                  )}
                </tr>
              ))}
              {data && data.content.length === 0 && (
                <tr>
                  <td colSpan={canWrite ? 7 : 6} className="text-center text-body-secondary py-5">
                    {hasFilters ? t('member.noMatch') : t('member.empty')}
                    {!hasFilters && canWrite && <div className="mt-2"><button className="btn btn-primary btn-sm" onClick={() => setForm({ member: null })}>{t('member.addFirst')}</button></div>}
                  </td>
                </tr>
              )}
              {!data && !error && <tr><td colSpan={7} className="text-center text-body-secondary py-5">{t('member.loading')}</td></tr>}
            </tbody>
          </table>
        </div>

        <div className="card-footer bg-transparent">
          <Pagination page={page} size={size} total={data?.totalElements ?? 0} onPage={setPage} />
        </div>
      </div>

      {form && (
        <MemberFormModal
          member={form.member}
          categories={categories}
          onClose={() => setForm(null)}
          onSaved={(m, created) => {
            setForm(null)
            setFlash(created ? `${t('member.created')} ${m.memberNumber} ${m.firstName} ${m.lastName}.` : `${m.firstName} ${m.lastName} ${t('member.updated')}`)
            refresh()
          }}
        />
      )}
      {statusFor && (
        <MemberStatusModal
          member={statusFor}
          onClose={() => setStatusFor(null)}
          onSaved={(m) => {
            setStatusFor(null)
            setFlash(`${m.firstName} ${m.lastName} : ${t('member.statusChanged')} « ${t(statusKey[m.status])} ».`)
            refresh()
          }}
        />
      )}
      {importing && (
        <ImportMembersModal
          onClose={() => setImporting(false)}
          onImported={(n) => { setFlash(`${n} ${t('member.imported')}`); refresh() }}
        />
      )}
    </div>
  )
}
