import QRCode from 'qrcode'
import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'

interface Status { enabled: boolean; recoveryCodesLeft: number }
interface Setup { secret: string; otpauthUri: string }
type Session = Parameters<ReturnType<typeof useAuth>['adopt']>[0]

/** Double authentification (application type Google Authenticator) : activation, codes de secours, désactivation. */
export default function TwoFactorPanel() {
  const { session, adopt } = useAuth()
  const [status, setStatus] = useState<Status | null>(null)
  const [setup, setSetup] = useState<Setup | null>(null)
  const [qr, setQr] = useState('')
  const [code, setCode] = useState('')
  const [password, setPassword] = useState('')
  const [disabling, setDisabling] = useState(false)
  const [codes, setCodes] = useState<string[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const refresh = useCallback(() => {
    api<Status>('/v1/account/2fa', {}, session?.token).then(setStatus).catch((e: Error) => setError(e.message))
  }, [session?.token])
  useEffect(() => { refresh() }, [refresh])

  async function run(fn: () => Promise<void>) {
    setError(null); setBusy(true)
    try { await fn() } catch (e) { setError(e instanceof Error ? e.message : 'Erreur inconnue') } finally { setBusy(false) }
  }

  const start = () => run(async () => {
    const s = await api<Setup>('/v1/account/2fa/setup', { method: 'POST' }, session?.token)
    setQr(await QRCode.toDataURL(s.otpauthUri, { margin: 1, width: 192 }))
    setSetup(s); setCode(''); setFlash(null)
  })

  const enable = (e: FormEvent) => { e.preventDefault(); void run(async () => {
    const r = await api<{ recoveryCodes: string[]; session: Session }>('/v1/account/2fa/enable', { method: 'POST', body: JSON.stringify({ code }) }, session?.token)
    adopt(r.session)
    setCodes(r.recoveryCodes); setSetup(null); setCode('')
  }) }

  const disable = (e: FormEvent) => { e.preventDefault(); void run(async () => {
    const s = await api<Session>('/v1/account/2fa/disable', { method: 'POST', body: JSON.stringify({ password, code }) }, session?.token)
    adopt(s)
    setDisabling(false); setPassword(''); setCode(''); setFlash('Double authentification désactivée.')
  }) }

  // le changement de session (jeton) relance la lecture de l'état
  useEffect(() => { if (!codes) refresh() }, [codes, refresh, session?.token])

  return (
    <div className="card border-0 shadow-sm" style={{ maxWidth: 520 }}>
      <div className="card-body">
        <h2 className="h6 mb-1"><i className="bi bi-shield-lock me-2" />Double authentification</h2>
        {status && (
          <p className="small text-body-secondary">
            {status.enabled
              ? <>Active — votre code est demandé à chaque connexion. Codes de secours restants : <strong>{status.recoveryCodesLeft}</strong>.</>
              : 'Désactivée. Ajoutez une seconde protection : un code temporaire généré par une application sur votre téléphone (Google Authenticator, Microsoft Authenticator, FreeOTP…).'}
          </p>
        )}
        {flash && <div className="alert alert-success py-2" role="status">{flash}</div>}
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}

        {codes && (
          <div className="alert alert-warning" role="status">
            <p className="fw-medium mb-2">Conservez ces codes de secours, ils ne seront plus affichés.</p>
            <p className="small mb-2">Chacun ne sert qu'une fois, si vous perdez votre téléphone.</p>
            <ul className="list-unstyled font-monospace mb-3 row row-cols-2" data-testid="recovery-codes">
              {codes.map((c) => <li key={c} className="col">{c}</li>)}
            </ul>
            <button className="btn btn-sm btn-outline-dark me-2" onClick={() => void navigator.clipboard?.writeText(codes.join('\n'))}>Copier</button>
            <button className="btn btn-sm btn-dark" onClick={() => { setCodes(null); setFlash('Double authentification activée.') }}>J'ai conservé mes codes</button>
          </div>
        )}

        {!codes && status && !status.enabled && !setup && (
          <button className="btn btn-primary" disabled={busy} onClick={start}>Activer la double authentification</button>
        )}

        {setup && (
          <form onSubmit={enable}>
            <ol className="small ps-3">
              <li>Ouvrez votre application d'authentification et scannez ce QR code.</li>
              <li>Ou saisissez ce secret à la main : <code className="user-select-all">{setup.secret}</code></li>
              <li>Entrez le code à 6 chiffres affiché pour confirmer.</li>
            </ol>
            <img src={qr} alt="QR code à scanner" width={192} height={192} className="mb-3 border rounded" />
            <div className="input-group mb-2">
              <input className="form-control" inputMode="numeric" autoComplete="one-time-code" placeholder="123456" aria-label="Code à 6 chiffres"
                value={code} onChange={(e) => setCode(e.target.value)} required maxLength={7} />
              <button className="btn btn-primary" disabled={busy}>Confirmer</button>
            </div>
            <button type="button" className="btn btn-link btn-sm p-0" onClick={() => setSetup(null)}>Annuler</button>
          </form>
        )}

        {!codes && status?.enabled && !disabling && (
          <button className="btn btn-outline-danger" onClick={() => { setDisabling(true); setError(null); setFlash(null) }}>Désactiver…</button>
        )}
        {disabling && (
          <form onSubmit={disable}>
            <div className="mb-2">
              <label className="form-label small" htmlFor="tf-pwd">Mot de passe</label>
              <input id="tf-pwd" type="password" className="form-control" value={password} onChange={(e) => setPassword(e.target.value)} required />
            </div>
            <div className="mb-3">
              <label className="form-label small" htmlFor="tf-code">Code de l'application (ou code de secours)</label>
              <input id="tf-code" className="form-control" autoComplete="one-time-code" value={code} onChange={(e) => setCode(e.target.value)} required maxLength={16} />
            </div>
            <button className="btn btn-danger me-2" disabled={busy}>Désactiver</button>
            <button type="button" className="btn btn-light" onClick={() => setDisabling(false)}>Annuler</button>
          </form>
        )}
      </div>
    </div>
  )
}
