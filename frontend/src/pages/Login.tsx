import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { Sex } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

export default function Login() {
  const { login, verifyAdmin, register } = useAuth()
  const { language, setLanguage, t } = useLanguage()
  const [challenge, setChallenge] = useState<string | null>(null)
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [org, setOrg] = useState('')
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [verificationCode, setVerificationCode] = useState('')
  const [verificationSent, setVerificationSent] = useState(false)
  const [registrationNotice, setRegistrationNotice] = useState('')
  const [verificationAvailable, setVerificationAvailable] = useState<boolean | null>(null)
  const [sex, setSex] = useState<Sex | ''>('')
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [resetByEmail, setResetByEmail] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    api<{ passwordResetByEmail: boolean; emailVerificationAvailable: boolean }>('/v1/auth/config')
      .then((config) => { if (!cancelled) { setResetByEmail(config.passwordResetByEmail); setVerificationAvailable(config.emailVerificationAvailable) } })
      .catch(() => { /* sans réponse : le message d’aide par défaut reste affiché */ })
    return () => { cancelled = true }
  }, [])

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setRegistrationNotice('')
    setBusy(true)
    try {
      if (mode === 'login') {
        if (challenge) await verifyAdmin(challenge, verificationCode)
        else {
          const next = await login(email, password)
          if (next) { setChallenge(next); setPassword(''); setVerificationCode('') }
        }
      }
      else if (!verificationSent) {
        await api<void>('/v1/auth/register/request-code', { method: 'POST', body: JSON.stringify({ email: email.trim() }) })
        setVerificationSent(true)
        setRegistrationNotice(t('auth.codeSent'))
      } else await register(org, name, email.trim(), password, sex || null, verificationCode.trim())
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('auth.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  const switchMode = () => {
    setMode((current) => current === 'login' ? 'register' : 'login')
    setError(null)
    setRegistrationNotice('')
    setChallenge(null)
    setVerificationSent(false)
    setVerificationCode('')
  }

  async function resendCode() {
    setError(null)
    setRegistrationNotice('')
    setBusy(true)
    try {
      await api<void>('/v1/auth/register/request-code', { method: 'POST', body: JSON.stringify({ email: email.trim() }) })
      setRegistrationNotice(t('auth.codeSent'))
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('auth.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="mb-login-page">
      <div className="mb-login-shell">
        <section className="mb-login-story" aria-label={t('auth.storyEyebrow')}>
          <Link to="/login" className="mb-login-brand"><img className="mb-login-mark" src="/mbotaay-logo.png" alt="" /><span>Mbotaay</span></Link>
          <div className="mb-login-story-copy">
            <span className="mb-login-eyebrow">{t('auth.storyEyebrow')}</span>
            <h1>{t('auth.storyHeading')}</h1>
            <p>{t('auth.storyBody')}</p>
            <div className="mb-login-topics"><span><i className="bi bi-arrow-repeat" />{t('nav.tontines')}</span><span><i className="bi bi-cash-coin" />{t('nav.contributions')}</span><span><i className="bi bi-safe2" />{t('nav.cashbox')}</span></div>
          </div>
          <div className="mb-login-community" aria-hidden="true">
            <div className="mb-login-orbit" /><div className="mb-login-orbit-inner" />
            <span className="mb-login-avatar avatar-one">AD</span><span className="mb-login-avatar avatar-two">FS</span>
            <span className="mb-login-avatar avatar-three">MN</span><span className="mb-login-avatar avatar-four">AS</span>
            <span className="mb-login-avatar avatar-five">ND</span><span className="mb-login-avatar avatar-six">BD</span>
            <span className="mb-login-community-center"><i className="bi bi-people-fill" /></span>
          </div>
          <p className="mb-login-story-foot"><i className="bi bi-shield-check" />{t('auth.storyFoot')}</p>
          <span className="mb-login-decoration decoration-one" aria-hidden="true" /><span className="mb-login-decoration decoration-two" aria-hidden="true" />
        </section>

        <section className="mb-login-panel">
          <div className="mb-login-panel-top">
            <Link to="/login" className="mb-login-brand mb-login-mobile-brand"><img className="mb-login-mark" src="/mbotaay-logo.png" alt="" /><span>Mbotaay</span></Link>
            <label className="visually-hidden" htmlFor="login-language">{t('language.label')}</label>
            <select id="login-language" className="form-select form-select-sm mb-login-language" value={language} onChange={(event) => setLanguage(event.target.value as 'fr' | 'wo')} aria-label={t('language.label')}>
              <option value="fr">{t('language.french')}</option><option value="wo">{t('language.wolof')}</option>
            </select>
          </div>

            <form onSubmit={submit} className="mb-login-form">
              <span className="mb-login-form-icon"><i className={`bi ${mode === 'login' ? 'bi-person-check' : 'bi-people'}`} aria-hidden="true" /></span>
              <h2>{mode === 'login' ? t('auth.signInTitle') : t('auth.register')}</h2>
              <p className="mb-login-intro">{mode === 'login' ? t('auth.workspaceIntro') : t('auth.registerIntro')}</p>

              {mode === 'register' && verificationSent && <>
                <label className="form-label" htmlFor="login-org">{t('auth.orgName')}</label>
                <input id="login-org" className="form-control mb-login-input" autoComplete="organization" value={org} onChange={(event) => setOrg(event.target.value)} required />
                <label className="form-label" htmlFor="login-name">{t('auth.fullName')}</label>
                <input id="login-name" className="form-control mb-login-input" autoComplete="name" value={name} onChange={(event) => setName(event.target.value)} required />
                <label className="form-label" htmlFor="login-sex">{t('account.sex')}</label>
                <select id="login-sex" className="form-select mb-login-input" value={sex} onChange={(event) => setSex(event.target.value as Sex | '')}>
                  <option value="">{t('account.sexUnspecified')}</option><option value="F">{t('member.form.female')}</option><option value="M">{t('member.form.male')}</option>
                </select>
              </>}

              {mode === 'login' && challenge ? <>
                <p className="form-text">{t('auth.adminCodeSent')}</p>
                <label className="form-label" htmlFor="admin-code">{t('auth.verificationCode')}</label>
                <input id="admin-code" className="form-control mb-login-input" inputMode="numeric" autoComplete="one-time-code"
                  pattern="[0-9]{6}" maxLength={6} value={verificationCode}
                  onChange={event => setVerificationCode(event.target.value.replace(/\D/g, '').slice(0, 6))} required />
                <button type="button" className="btn btn-link" onClick={() => { setChallenge(null); setVerificationCode(''); setError(null) }}>{t('auth.backToLogin')}</button>
              </> : mode === 'login' ? <>
                <label className="form-label" htmlFor="login-email">{t('auth.email')}</label>
                <input id="login-email" type="email" className="form-control mb-login-input" autoComplete="username" autoFocus value={email} onChange={(event) => setEmail(event.target.value)} required />
              </> : <>
                <label className="form-label mt-2" htmlFor="login-email">{t('auth.email')}</label>
                <input id="login-email" type="email" className="form-control mb-login-input" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} disabled={verificationSent} required />
                {!verificationSent && <>
                  {verificationAvailable === false && <div className="alert alert-warning py-2 mt-2">{t('auth.emailVerificationUnavailable')}</div>}
                  {error && <div role="alert" className="alert alert-danger py-2 mt-2">{error}</div>}
                  <button type="submit" disabled={busy || verificationAvailable === false} className="btn btn-primary mb-login-submit w-100 mt-3">{busy ? t('auth.wait') : t('auth.sendCode')}</button>
                </>}
              </>}

              {((mode === 'login' && !challenge) || (mode === 'register' && verificationSent)) && <>
                {mode === 'register' && <div className="mt-3">
                  <label className="form-label" htmlFor="registration-code">{t('auth.verificationCode')}</label>
                  <div className="input-group mb-login-input">
                    <input id="registration-code" type="text" className="form-control" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} value={verificationCode} onChange={(event) => setVerificationCode(event.target.value.replace(/\D/g, '').slice(0, 6))} required />
                    <button type="button" className="btn btn-outline-secondary" onClick={() => void resendCode()} disabled={busy}>{t('auth.resendCode')}</button>
                  </div>
                  <div className="form-text">{t('auth.codeExpiry')}</div>
                </div>}
                <label className="form-label" htmlFor="login-password">{t('auth.password')}</label>
                <div className="mb-login-password-wrap">
                  <input id="login-password" type={showPassword ? 'text' : 'password'} className="form-control mb-login-input" autoComplete={mode === 'login' ? 'current-password' : 'new-password'} minLength={mode === 'register' ? 10 : undefined} value={password} onChange={(event) => setPassword(event.target.value)} required />
                  <button type="button" className="mb-login-password-toggle" onClick={() => setShowPassword((visible) => !visible)} aria-label={t(showPassword ? 'auth.hidePassword' : 'auth.showPassword')} title={t(showPassword ? 'auth.hidePassword' : 'auth.showPassword')}><i className={`bi ${showPassword ? 'bi-eye-slash' : 'bi-eye'}`} aria-hidden="true" /></button>
                </div>
              </>}

              {mode === 'register' && verificationSent && <p className="mb-login-hint">{t('auth.passwordMin')}</p>}
              {mode === 'login' && !challenge && <div className="mb-login-forgot">{resetByEmail ? <Link to="/mot-de-passe-oublie">{t('auth.forgotPassword')}</Link> : <span>{t('auth.forgotPasswordHelp')}</span>}</div>}
              {error && (mode === 'login' || verificationSent) && <div role="alert" className="alert alert-danger py-2 mb-login-error">{error}</div>}
              {registrationNotice && verificationSent && <div role="status" className="alert alert-success py-2 mt-2">{registrationNotice}</div>}

              {(mode === 'login' || verificationSent) && <button disabled={busy} className="btn btn-primary mb-login-submit w-100">{busy ? t('auth.wait') : mode === 'login' ? t('auth.login') : t('auth.finishRegistration')}</button>}
              <p className="mb-login-switch"><span>{mode === 'login' ? t('auth.registerPrompt') : t('auth.loginPrompt')}</span><button type="button" onClick={switchMode}>{mode === 'login' ? t('auth.register') : t('auth.login')}</button></p>
            </form>

          <p className="mb-login-secure"><i className="bi bi-lock-fill" aria-hidden="true" />{t('auth.secureConnection')}</p>
          <p className="mb-login-copyright">© {new Date().getFullYear()} Mbaroodi</p>
        </section>
      </div>
    </main>
  )
}
