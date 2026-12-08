import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import Layout from './components/Layout'
import { useAuth } from './lib/auth'
import { hasAnyPermission, hasPermission, type Session } from './lib/api'
import { useLanguage } from './lib/i18n'

const Account = lazy(() => import('./pages/Account'))
const Contributions = lazy(() => import('./pages/Contributions'))
const Dashboard = lazy(() => import('./pages/Dashboard'))
const Expenses = lazy(() => import('./pages/Expenses'))
const ForgotPassword = lazy(() => import('./pages/ForgotPassword'))
const ForcedPasswordChange = lazy(() => import('./pages/ForcedPasswordChange'))
const Login = lazy(() => import('./pages/Login'))
const Members = lazy(() => import('./pages/Members'))
const Loans = lazy(() => import('./pages/Loans'))
const LedgerJournal = lazy(() => import('./pages/LedgerJournal'))
const MySpace = lazy(() => import('./pages/MySpace'))
const Penalties = lazy(() => import('./pages/Penalties'))
const PlatformDashboard = lazy(() => import('./pages/PlatformDashboard'))
const PlatformSecurity = lazy(() => import('./pages/PlatformSecurity'))
const RolePermissions = lazy(() => import('./pages/RolePermissions'))
const TontineDetail = lazy(() => import('./pages/TontineDetail'))
const SetPassword = lazy(() => import('./pages/SetPassword'))
const Tontines = lazy(() => import('./pages/Tontines'))
const Users = lazy(() => import('./pages/Users'))

const LoadingPage = () => { const { t } = useLanguage(); return <div className="p-4 text-center text-body-secondary" role="status">{t('ui.loading')}</div> }
const homePath = (s:Session) => hasPermission(s,'DASHBOARD_READ')?'/' : hasPermission(s,'MEMBER_READ')?'/membres' : hasPermission(s,'TONTINE_READ')?'/tontines' : hasPermission(s,'PAYMENT_RECORD')?'/cotisations' : hasAnyPermission(s,'EXPENSE_MANAGE','EXPENSE_VALIDATE')?'/caisse' : hasAnyPermission(s,'LOAN_MANAGE','LOAN_VALIDATE')?'/financements' : hasPermission(s,'LEDGER_READ')?'/journal' : hasAnyPermission(s,'PENALTY_MANAGE','PENALTY_VALIDATE')?'/penalites' : '/compte'

export default function App() {
  const { session } = useAuth()
  if (!session) {
    return (
      <Suspense fallback={<LoadingPage />}>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/mot-de-passe-oublie" element={<ForgotPassword />} />
        <Route path="/definir-mot-de-passe" element={<SetPassword />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
      </Suspense>
    )
  }
  if (session.mustChangePassword) return <ForcedPasswordChange />
  if (session.twoFactorEnrollmentRequired) {
    return (
      <Suspense fallback={<LoadingPage />}>
      <Routes>
        <Route element={<Layout />}>
          <Route path="compte" element={<Account />} />
          <Route path="*" element={<Navigate to="/compte" replace />} />
        </Route>
      </Routes>
      </Suspense>
    )
  }
  // Le propriétaire de la plateforme n'a accès qu'à la sécurité de la plateforme et à son compte.
  if (session.role === 'PLATFORM_ADMIN') {
    return (
      <Suspense fallback={<LoadingPage />}>
      <Routes>
        <Route element={<Layout />}>
          <Route path="plateforme" element={<PlatformDashboard />} />
          <Route path="plateforme/securite" element={<PlatformSecurity />} />
          <Route path="compte" element={<Account />} />
          <Route path="*" element={<Navigate to="/plateforme" replace />} />
        </Route>
      </Routes>
      </Suspense>
    )
  }
  // Un membre n'a accès qu'à son espace personnel et à son mot de passe.
  if (session.role === 'MEMBER') {
    return (
      <Suspense fallback={<LoadingPage />}>
      <Routes>
        <Route element={<Layout />}>
          <Route path="mon-espace" element={<MySpace />} />
          <Route path="compte" element={<Account />} />
          <Route path="*" element={<Navigate to="/mon-espace" replace />} />
        </Route>
      </Routes>
      </Suspense>
    )
  }
  return (
    <Suspense fallback={<LoadingPage />}>
    <Routes>
      <Route element={<Layout />}>
        <Route index element={hasPermission(session,'DASHBOARD_READ')?<Dashboard />:<Navigate to={homePath(session)} replace />} />
        <Route path="membres" element={hasPermission(session,'MEMBER_READ')?<Members />:<Navigate to={homePath(session)} replace />} />
        <Route path="tontines" element={hasPermission(session,'TONTINE_READ')?<Tontines />:<Navigate to={homePath(session)} replace />} />
        <Route path="tontines/:id" element={hasPermission(session,'TONTINE_READ')?<TontineDetail />:<Navigate to={homePath(session)} replace />} />
        <Route path="cotisations" element={hasPermission(session,'PAYMENT_RECORD')?<Contributions />:<Navigate to={homePath(session)} replace />} />
        <Route path="utilisateurs" element={session.role === 'ORG_ADMIN' ? <Users /> : <Navigate to="/" replace />} />
        <Route path="permissions" element={session.role === 'ORG_ADMIN' ? <RolePermissions /> : <Navigate to="/" replace />} />
        <Route path="penalites" element={hasAnyPermission(session,'PENALTY_MANAGE','PENALTY_VALIDATE')?<Penalties />:<Navigate to={homePath(session)} replace />} />
        <Route path="compte" element={<Account />} />
        <Route path="caisse" element={hasAnyPermission(session,'EXPENSE_MANAGE','EXPENSE_VALIDATE')?<Expenses />:<Navigate to={homePath(session)} replace />} />
        <Route path="financements" element={hasAnyPermission(session,'LOAN_MANAGE','LOAN_VALIDATE')?<Loans />:<Navigate to={homePath(session)} replace />} />
        <Route path="journal" element={hasPermission(session,'LEDGER_READ')?<LedgerJournal />:<Navigate to={homePath(session)} replace />} />
        <Route path="*" element={<Navigate to={homePath(session)} replace />} />
      </Route>
    </Routes>
    </Suspense>
  )
}
