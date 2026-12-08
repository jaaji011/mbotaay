import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import type { Sex } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

export default function Login() {
  const { login, register, verifyTwoFactor } = useAuth()
  const { language, setLanguage, t } = useLanguage()
  const [challenge, setChallenge] = useState<string | null>(null)
  const [code, setCode] = useState('')
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [org, setOrg] = useState('')
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [sex, setSex] = useState<Sex | ''>('')
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [resetByEmail, setResetByEmail] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    api<{ passwordResetByEmail: boolean }>('/v1/auth/config')
      .then((config) => { if (!cancelled) setResetByEmail(config.passwordResetByEmail) })
      .catch(() => { /* sans réponse : le message d’aide par défaut reste affiché */ })
    return () => { cancelled = true }
  }, [])

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setBusy(true)
    try {
      if (challenge) await verifyTwoFactor(challenge, code)
      else if (mode === 'login') {
        const result = await login(email, password)
        if (result) { setChallenge(result.challengeToken); setCode('') }
      } else await register(org, name, email, password, sex || null)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('auth.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  const switchMode = () => {
    setMode((current) => current === 'login' ? 'register' : 'login')
    setError(null)
  }

  return (
    <main className="mb-login-page">
      <div className="mb-login-shell">
        <section className="mb-login-story" aria-label={t('auth.storyEyebrow')}>
          <Link to="/login" className="mb-login-brand"><span className="mb-login-mark">M</span><span>Mbotaay</span></Link>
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
            <Link to="/login" className="mb-login-brand mb-login-mobile-brand"><span className="mb-login-mark">M</span><span>Mbotaay</span></Link>
            <label className="visually-hidden" htmlFor="login-language">{t('language.label')}</label>
            <select id="login-language" className="form-select form-select-sm mb-login-language" value={language} onChange={(event) => setLanguage(event.target.value as 'fr' | 'wo')} aria-label={t('language.label')}>
              <option value="fr">{t('language.french')}</option><option value="wo">{t('language.wolof')}</option>
            </select>
          </div>

          {challenge ? (
            <form onSubmit={submit} className="mb-login-form">
              <span className="mb-login-form-icon"><i className="bi bi-shield-lock" aria-hidden="true" /></span>
              <h2>{t('auth.twoFactorTitle')}</h2><p className="mb-login-intro">{t('auth.twoFactorHelp')}</p>
              {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
              <label className="form-label" htmlFor="two-factor-code">{t('auth.code')}</label>
              <input id="two-factor-code" className="form-control form-control-lg mb-login-input text-center" autoComplete="one-time-code" inputMode="text" autoFocus value={code} onChange={(event) => setCode(event.target.value)} required maxLength={16} />
              <button disabled={busy} className="btn btn-primary mb-login-submit w-100">{busy ? t('auth.wait') : t('auth.verify')}</button>
              <button type="button" className="btn btn-link mb-login-secondary w-100" onClick={() => { setChallenge(null); setCode(''); setError(null); setPassword('') }}>{t('auth.back')}</button>
            </form>
          ) : (
            <form onSubmit={submit} className="mb-login-form">
              <span className="mb-login-form-icon"><i className={`bi ${mode === 'login' ? 'bi-person-check' : 'bi-people'}`} aria-hidden="true" /></span>
              <h2>{mode === 'login' ? t('auth.signInTitle') : t('auth.register')}</h2>
              <p className="mb-login-intro">{mode === 'login' ? t('auth.workspaceIntro') : t('auth.registerIntro')}</p>

              {mode === 'register' && <>
                <label className="form-label" htmlFor="login-org">{t('auth.orgName')}</label>
                <input id="login-org" className="form-control mb-login-input" autoComplete="organization" value={org} onChange={(event) => setOrg(event.target.value)} required />
                <label className="form-label" htmlFor="login-name">{t('auth.fullName')}</label>
                <input id="login-name" className="form-control mb-login-input" autoComplete="name" value={name} onChange={(event) => setName(event.target.value)} required />
                <label className="form-label" htmlFor="login-sex">{t('account.sex')}</label>
                <select id="login-sex" className="form-select mb-login-input" value={sex} onChange={(event) => setSex(event.target.value as Sex | '')}>
                  <option value="">{t('account.sexUnspecified')}</option><option value="F">{t('member.form.female')}</option><option value="M">{t('member.form.male')}</option>
                </select>
              </>}

              <label className="form-label" htmlFor="login-email">{t('auth.email')}</label>
              <input id="login-email" type="email" className="form-control mb-login-input" autoComplete="email" autoFocus={mode === 'login'} value={email} onChange={(event) => setEmail(event.target.value)} required />

              <label className="form-label" htmlFor="login-password">{t('auth.password')}</label>
              <div className="mb-login-password-wrap">
                <input id="login-password" type={showPassword ? 'text' : 'password'} className="form-control mb-login-input" autoComplete={mode === 'login' ? 'current-password' : 'new-password'} minLength={mode === 'register' ? 10 : undefined} value={password} onChange={(event) => setPassword(event.target.value)} required />
                <button type="button" className="mb-login-password-toggle" onClick={() => setShowPassword((visible) => !visible)} aria-label={t(showPassword ? 'auth.hidePassword' : 'auth.showPassword')} title={t(showPassword ? 'auth.hidePassword' : 'auth.showPassword')}><i className={`bi ${showPassword ? 'bi-eye-slash' : 'bi-eye'}`} aria-hidden="true" /></button>
              </div>

              {mode === 'register' && <p className="mb-login-hint">{t('auth.passwordMin')}</p>}
              {mode === 'login' && <div className="mb-login-forgot">{resetByEmail ? <Link to="/mot-de-passe-oublie">{t('auth.forgotPassword')}</Link> : <span>{t('auth.forgotPasswordHelp')}</span>}</div>}
              {error && <div role="alert" className="alert alert-danger py-2 mb-login-error">{error}</div>}

              <button disabled={busy} className="btn btn-primary mb-login-submit w-100">{busy ? t('auth.wait') : mode === 'login' ? t('auth.login') : t('auth.register')}</button>
              <p className="mb-login-switch"><span>{mode === 'login' ? t('auth.registerPrompt') : t('auth.loginPrompt')}</span><button type="button" onClick={switchMode}>{mode === 'login' ? t('auth.register') : t('auth.login')}</button></p>
            </form>
          )}

          <p className="mb-login-secure"><i className="bi bi-lock-fill" aria-hidden="true" />{t('auth.secureConnection')}</p>
        </section>
      </div>
    </main>
  )
}
