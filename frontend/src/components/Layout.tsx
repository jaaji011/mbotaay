import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from '../lib/auth'
import { hasAnyPermission, hasPermission, type Permission } from '../lib/api'
import { applyTheme, readTheme, type Theme } from '../lib/theme'
import { api } from '../lib/api'
import { applyBrandColor, type OrganizationBranding } from '../lib/branding'
import { useLanguage, type TranslationKey } from '../lib/i18n'
import { roleTranslationKey } from '../lib/users'

interface NavItem { to: string; label: TranslationKey; icon: string; end?: boolean; adminOnly?: boolean; memberOnly?: boolean; platformOnly?: boolean; permission?: Permission; anyPermission?: Permission[] }
interface SearchResult { type: 'MEMBER' | 'TONTINE' | 'PAYMENT' | 'LEDGER'; title: string; subtitle: string; href: string }
const nav: { title: string; items: NavItem[] }[] = [
  { title: 'nav.platform', items: [
    { to: '/plateforme', label: 'nav.dashboard', icon: 'bi-speedometer2', end: true, platformOnly: true },
    { to: '/plateforme/securite', label: 'nav.security', icon: 'bi-shield-exclamation', platformOnly: true },
  ] },
  { title: 'nav.mySpace', items: [{ to: '/mon-espace', label: 'nav.myContributions', icon: 'bi-wallet2', memberOnly: true }] },
  { title: 'nav.main', items: [{ to: '/', label: 'nav.dashboard', icon: 'bi-speedometer2', end: true, permission:'DASHBOARD_READ' }] },
  {
    title: 'nav.management',
    items: [
      { to: '/membres', label: 'nav.members', icon: 'bi-people', permission:'MEMBER_READ' },
      { to: '/tontines', label: 'nav.tontines', icon: 'bi-arrow-repeat', permission:'TONTINE_READ' },
      { to: '/cotisations', label: 'nav.contributions', icon: 'bi-cash-coin', permission:'PAYMENT_RECORD' },
      { to: '/caisse', label: 'nav.cashbox', icon: 'bi-safe2', anyPermission:['EXPENSE_MANAGE','EXPENSE_VALIDATE'] },
      { to: '/financements', label: 'nav.loans', icon: 'bi-bank', anyPermission:['LOAN_MANAGE','LOAN_VALIDATE'] },
      { to: '/journal', label: 'nav.journal', icon: 'bi-journal-text', permission:'LEDGER_READ' },
      { to: '/penalites', label: 'nav.penalties', icon: 'bi-exclamation-triangle', anyPermission:['PENALTY_MANAGE','PENALTY_VALIDATE'] },
    ],
  },
  { title: 'nav.admin', items: [{ to: '/utilisateurs', label: 'nav.users', icon: 'bi-person-gear', adminOnly: true }, { to: '/permissions', label: 'nav.permissions', icon: 'bi-shield-lock', adminOnly: true }] },
]
export const pageTitles: Record<string, TranslationKey> = {
  '/': 'nav.dashboard', '/membres': 'nav.members', '/tontines': 'nav.tontines', '/cotisations': 'nav.contributions',
  '/caisse': 'nav.cashbox', '/financements': 'nav.loans', '/journal': 'nav.journal', '/penalites': 'nav.penalties',
  '/utilisateurs': 'nav.users', '/permissions': 'nav.permissions', '/plateforme': 'nav.dashboard', '/plateforme/securite': 'nav.platformSecurity',
  '/compte': 'nav.account', '/mon-espace': 'nav.myContributions',
}

export default function Layout() {
  const { session, logout } = useAuth()
  const { language, setLanguage, t } = useLanguage()
  const [open, setOpen] = useState(false)
  const [theme, setTheme] = useState<Theme>(readTheme)
  const [searchQuery, setSearchQuery] = useState('')
  const [searchResults, setSearchResults] = useState<SearchResult[]>([])
  const [searching, setSearching] = useState(false)
  const [organizationName, setOrganizationName] = useState('Mbotaay')
  useEffect(() => {
    setOrganizationName('Mbotaay')
    if (!session?.token) return
    api<OrganizationBranding>('/v1/organization/branding', {}, session.token)
      .then((branding) => {
        setOrganizationName(branding.organizationName?.trim() || 'Mbotaay')
        applyBrandColor(branding.primaryColor)
      })
      .catch(() => applyBrandColor('#0f766e'))
  }, [session?.token, session?.organizationId])
  const { pathname } = useLocation()
  const titleKey = pageTitles[pathname] ?? (pathname.startsWith('/tontines/') ? 'nav.tontines' : '')
  const title = titleKey ? t(titleKey) : ''
  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark'
    applyTheme(next, true)
    setTheme(next)
  }
  useEffect(() => {
    const query = searchQuery.trim()
    if (!session?.token || query.length < 2) { setSearchResults([]); setSearching(false); return }
    let cancelled = false
    setSearching(true)
    const timer = window.setTimeout(() => {
      api<SearchResult[]>(`/v1/search?q=${encodeURIComponent(query)}`, {}, session.token)
        .then((items) => { if (!cancelled) setSearchResults(items) })
        .catch(() => { if (!cancelled) setSearchResults([]) })
        .finally(() => { if (!cancelled) setSearching(false) })
    }, 250)
    return () => { cancelled = true; window.clearTimeout(timer) }
  }, [searchQuery, session?.token])

  const visibleNav = nav
    .map((group) => ({ ...group, items: group.items.filter((item) => session?.role === 'PLATFORM_ADMIN'
      ? item.platformOnly
      : !item.platformOnly && (!item.adminOnly || session?.role === 'ORG_ADMIN') && (!item.memberOnly || session?.role === 'MEMBER') && (item.memberOnly || session?.role !== 'MEMBER') && (!item.permission || hasPermission(session, item.permission)) && (!item.anyPermission || hasAnyPermission(session, ...item.anyPermission))) }))
    .filter((group) => group.items.length > 0)
  const mobileNavItems = visibleNav.flatMap((group) => group.items)
    .filter((item) => ['/', '/plateforme', '/mon-espace', '/membres', '/tontines', '/cotisations', '/plateforme/securite'].includes(item.to))
    .slice(0, 4)

  return (
    <>
      <aside className={`mb-sidebar ${open ? 'open' : ''}`}>
        <Link className="mb-brand" to={session?.role === 'PLATFORM_ADMIN' ? '/plateforme' : session?.role === 'MEMBER' ? '/mon-espace' : '/'} onClick={() => setOpen(false)}><img className="mb-brand-mark" src="/mbotaay-logo.png" alt="" /><span>Mbotaay<small>{t('ui.communityManagement')}</small></span></Link>
        {visibleNav.map((g) => (
          <div key={g.title}>
            <div className="mb-nav-title">{t(g.title as TranslationKey)}</div>
            <nav className="mb-nav">
              {g.items.map((i) => (
                <NavLink key={i.to} to={i.to} end={i.end} onClick={() => setOpen(false)}>
                  <i className={`bi ${i.icon}`} /> {t(i.label)}
                </NavLink>
              ))}
            </nav>
          </div>
        ))}
      </aside>
      <div className={`mb-backdrop ${open ? 'open' : ''}`} onClick={() => setOpen(false)} />

      <div className="mb-content">
        <header className="mb-topbar navbar bg-body px-3 sticky-top">
          <button className="btn btn-outline-secondary d-lg-none" onClick={() => setOpen(true)} aria-label={t('ui.openMenu')}>
            <i className="bi bi-list" />
          </button>
          <div className="ms-auto d-flex align-items-center gap-2">
            <div className="mb-global-search">
              <div className="input-group">
                <span className="input-group-text bg-body"><i className="bi bi-search" aria-hidden="true" /></span>
                <input className="form-control" type="search" placeholder={t('ui.search')} aria-label={t('ui.searchGlobal')} aria-expanded={searchQuery.trim().length >= 2}
                  value={searchQuery} onChange={(event) => setSearchQuery(event.target.value)} onFocus={() => setSearching(false)} />
              </div>
              {searchQuery.trim().length >= 2 && <div className="mb-search-results shadow" role="listbox" aria-label={t('ui.searchGlobal')}>
                {searching ? <div className="p-3 small text-body-secondary">{t('ui.searching')}</div>
                  : searchResults.length ? searchResults.map((item, index) => <Link key={`${item.type}-${index}`} role="option" aria-selected="false" className="mb-search-result" to={item.href}
                    onClick={() => { setSearchQuery(''); setSearchResults([]) }}>
                    <span className="badge text-bg-primary">{t(item.type === 'MEMBER' ? 'type.member' : item.type === 'TONTINE' ? 'type.tontine' : item.type === 'PAYMENT' ? 'type.payment' : 'type.ledger')}</span>
                    <span className="min-w-0"><strong className="d-block text-truncate">{item.title}</strong><small className="text-body-secondary d-block text-truncate">{item.subtitle}</small></span>
                  </Link>)
                  : <div className="p-3 small text-body-secondary">{t('ui.noResults')}</div>}
              </div>}
            </div>
            <button className="btn btn-outline-secondary me-1" onClick={toggleTheme} aria-label={`${t('ui.theme')} ${theme === 'dark' ? t('ui.themeLight') : t('ui.themeDark')}`} title={`${t('ui.theme')} ${theme === 'dark' ? t('ui.themeLight') : t('ui.themeDark')}`}>
              <i className={`bi ${theme === 'dark' ? 'bi-sun' : 'bi-moon-stars'}`} aria-hidden="true" />
            </button>
            <label className="visually-hidden" htmlFor="mb-language">{t('language.label')}</label>
            <select id="mb-language" className="form-select form-select-sm w-auto" value={language} onChange={(event) => setLanguage(event.target.value as 'fr' | 'wo')} aria-label={t('language.label')}>
              <option value="fr">FR</option><option value="wo">WO</option>
            </select>
            <div className="dropdown">
            <button className="btn btn-outline-secondary d-flex align-items-center gap-2" data-bs-toggle="dropdown" aria-expanded="false">
              <i className="bi bi-person-circle fs-5" />
              <span className="d-none d-sm-inline">{session?.fullName}</span>
            </button>
            <ul className="dropdown-menu dropdown-menu-end">
              <li><span className="dropdown-item-text small text-body-secondary">{session ? t(roleTranslationKey(session.role, session.sex)) : ''}</span></li>
              <li><NavLink className="dropdown-item" to="/compte"><i className="bi bi-key me-2" />{t('ui.accountSecurity')}</NavLink></li>
              <li><hr className="dropdown-divider" /></li>
              <li><button className="dropdown-item" onClick={logout}><i className="bi bi-box-arrow-right me-2" />{t('ui.logout')}</button></li>
            </ul>
            </div>
          </div>
        </header>

        <main className="mb-main p-3 p-md-4">
          <div className="mb-page-heading d-flex flex-wrap justify-content-between align-items-center mb-4">
            <div><div className="mb-page-eyebrow">{organizationName}</div><h1 className="h4 mb-0">{title}</h1></div>
            <nav aria-label={t('ui.breadcrumb')}>
              <ol className="breadcrumb mb-0">
                <li className="breadcrumb-item">{organizationName}</li>
                <li className="breadcrumb-item active" aria-current="page">{title}</li>
              </ol>
            </nav>
          </div>
          <Outlet />
        </main>
        <footer className="mb-app-copyright">© {new Date().getFullYear()} Mbaroodi</footer>
        {mobileNavItems.length > 1 && <nav className="mb-mobile-nav" aria-label={t('ui.mobileNavigation')}>
          {mobileNavItems.map((item) => <NavLink key={item.to} to={item.to} end={item.end} onClick={() => setOpen(false)}><i className={`bi ${item.icon}`} /><span>{t(item.label)}</span></NavLink>)}
        </nav>}
      </div>
    </>
  )
}
