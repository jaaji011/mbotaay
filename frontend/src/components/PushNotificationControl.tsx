import { useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'

interface PushConfig { enabled: boolean; publicKey: string | null }

function applicationServerKey(value: string): Uint8Array {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/')
  const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')
  return Uint8Array.from(atob(padded), (char) => char.charCodeAt(0))
}

export default function PushNotificationControl() {
  const { session } = useAuth()
  const { language } = useLanguage()
  const wo = language === 'wo'
  const [config, setConfig] = useState<PushConfig | null>(null)
  const [subscription, setSubscription] = useState<PushSubscription | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const supported = typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window

  useEffect(() => {
    if (!supported) return
    let active = true
    api<PushConfig>('/v1/me/push/config', {}, session?.token)
      .then(setConfig)
      .catch(() => undefined)
    navigator.serviceWorker.register('/service-worker.js')
      .then((registration) => registration.pushManager.getSubscription())
      .then((value) => { if (active) setSubscription(value) })
      .catch(() => undefined)
    return () => { active = false }
  }, [session?.token, supported])

  async function enable() {
    if (!config?.enabled || !config.publicKey) return
    setBusy(true); setError(''); setNotice('')
    try {
      const permission = Notification.permission === 'default' ? await Notification.requestPermission() : Notification.permission
      if (permission !== 'granted') throw new Error(wo ? 'Danga mayul yëgle yi ci sa navigateur.' : 'Autorisez les notifications dans votre navigateur pour continuer.')
      const registration = await navigator.serviceWorker.register('/service-worker.js')
      const current = await registration.pushManager.getSubscription()
      const value = current ?? await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: applicationServerKey(config.publicKey) })
      const payload = value.toJSON()
      if (!payload.endpoint || !payload.keys?.p256dh || !payload.keys.auth) throw new Error(wo ? 'Données appareil yi matul.' : 'Les informations de cet appareil sont incomplètes.')
      await api('/v1/me/push/subscriptions', { method: 'PUT', body: JSON.stringify({ endpoint: payload.endpoint, keys: payload.keys }) }, session?.token)
      setSubscription(value)
      setNotice(wo ? 'Yëgle yi tàmbali nañu ci bii aparey.' : 'Les notifications sont activées sur cet appareil.')
    } catch (e) {
      setError(e instanceof Error ? e.message : (wo ? 'Mëneesul tàmbali yëgle yi.' : 'Impossible d’activer les notifications.'))
    } finally { setBusy(false) }
  }

  async function disable() {
    setBusy(true); setError(''); setNotice('')
    try {
      if (subscription) {
        await api('/v1/me/push/subscriptions', { method: 'DELETE', body: JSON.stringify({ endpoint: subscription.endpoint }) }, session?.token)
        await subscription.unsubscribe()
      }
      setSubscription(null)
      setNotice(wo ? 'Yëgle yi taxaw nañu ci bii aparey.' : 'Les notifications sont désactivées sur cet appareil.')
    } catch (e) {
      setError(e instanceof Error ? e.message : (wo ? 'Mëneesul taxawal yëgle yi.' : 'Impossible de désactiver les notifications.'))
    } finally { setBusy(false) }
  }

  return <section className="card border-0 shadow-sm"><div className="card-body d-flex flex-wrap align-items-center justify-content-between gap-3">
    <div className="me-auto"><h3 className="h6 mb-1">{wo ? 'Yëgle ci sa telefon' : 'Notifications sur ce téléphone'}</h3>
      <p className="small text-body-secondary mb-0">{wo ? 'Sa telefon moo tànn son bi. Mën nga ko soppi ci réglages yëgle yi.' : 'La sonnerie suit les réglages de notifications de votre téléphone.'}</p>
      {!supported && <div className="small text-warning mt-2">{wo ? 'Navigateur bii doxalul yëgle yi.' : 'Ce navigateur ne prend pas en charge les notifications push.'}</div>}
      {supported && config && !config.enabled && <div className="small text-body-secondary mt-2">{wo ? 'Yëgle yi soxlawuñu joxe ci serveur bi.' : 'Le service push doit être configuré par l’administrateur.'}</div>}
      {error && <div className="small text-danger mt-2" role="alert">{error}</div>}
      {notice && <div className="small text-success mt-2" role="status">{notice}</div>}
    </div>
    {supported && config?.enabled && <button type="button" className={`btn btn-sm ${subscription ? 'btn-outline-secondary' : 'btn-outline-primary'}`} disabled={busy} onClick={() => void (subscription ? disable() : enable())}>
      <i className={`bi ${subscription ? 'bi-bell-slash' : 'bi-bell'} me-1`} />{busy ? (wo ? 'Yoon...' : 'Patientez…') : subscription ? (wo ? 'Taxawal ci aparey bii' : 'Désactiver sur cet appareil') : (wo ? 'Tàmbali yëgle yi' : 'Activer les notifications')}
    </button>}
  </div></section>
}
