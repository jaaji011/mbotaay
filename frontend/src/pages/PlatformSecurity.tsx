import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'

interface Block {
  bucket: string
  key: string
  organizationName: string | null
  fullName: string | null
  email: string | null
  ip: string | null
  attempts: number
  lastAt: string
  retryAfterSeconds: number
}

const KIND: Record<string, TranslationKey> = {
  account_lock: 'security.kind.accountLock',
  login_account: 'security.kind.loginAccount', login_ip: 'security.kind.loginIp',
  twofactor: 'security.kind.twofactor', twofactor_ip: 'security.kind.twofactorIp',
  forgot: 'security.kind.forgot', reset: 'security.kind.reset', register: 'security.kind.register',
}
const wait = (s: number, t: (key: TranslationKey) => string) => {
  if (s < 0) return t('security.manual')
  if (s < 90) return `${s} ${t('security.unit.seconds')}`
  return s < 5400 ? `${Math.ceil(s / 60)} ${t('security.unit.minutes')}` : `${Math.ceil(s / 3600)} ${t('security.unit.hours')}`
}

/** Propriétaire de la plateforme : tous les blocages en cours, y compris ceux qui visent une adresse IP seule. */
export default function PlatformSecurity() {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [blocks, setBlocks] = useState<Block[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)

  const load = useCallback(() => {
    api<Block[]>('/v1/platform/security/blocks', {}, session?.token).then((b) => { setBlocks(b); setError(null) }).catch((e: Error) => setError(e.message))
  }, [session?.token])
  useEffect(() => { load() }, [load])

  async function unblock(b: Block) {
    try {
      await api<void>('/v1/platform/security/blocks/unblock', { method: 'POST', body: JSON.stringify({ bucket: b.bucket, key: b.key }) }, session?.token)
      setFlash(t('security.unblocked'))
      load()
    } catch (e) {
      setError(e instanceof Error ? e.message : t('security.unknownError'))
      load()
    }
  }

  return (
    <div className="d-flex flex-column gap-3">
      {flash && <div className="alert alert-success py-2 mb-0" role="status">{flash}</div>}
      {error && <div role="alert" className="alert alert-danger py-2 mb-0">{error}</div>}
      <div className="card border-0 shadow-sm">
        <div className="card-header bg-transparent d-flex justify-content-between align-items-center">
          <span className="text-body-secondary small">{t('security.platform.intro')}</span>
          <button className="btn btn-sm btn-light" onClick={load}><i className="bi bi-arrow-clockwise me-1" />{t('security.refresh')}</button>
        </div>
        <div className="table-responsive">
          <table className="table align-middle mb-0" aria-label={t('security.platform.intro')}>
            <thead className="table-light"><tr><th>{t('security.target')}</th><th>{t('security.reason')}</th><th>{t('security.attempts')}</th><th>{t('security.liftsIn')}</th><th className="text-end">{t('security.action')}</th></tr></thead>
            <tbody>
              {blocks?.map((b) => (
                <tr key={b.bucket + b.key}>
                  <td>
                    {b.email
                      ? <><span className="fw-medium">{b.fullName}</span><div className="small text-body-secondary">{b.email}{b.organizationName && ` · ${b.organizationName}`}</div></>
                      : <span className="font-monospace">{b.ip ?? b.key}</span>}
                    {b.email && b.ip && <div className="small text-body-secondary">{t('security.fromIp')} {b.ip}</div>}
                  </td>
                  <td>{KIND[b.bucket] ? t(KIND[b.bucket]) : b.bucket}{!b.email && <span className="ms-2 badge text-bg-secondary">{t('security.ipOnly')}</span>}</td>
                  <td>{b.attempts}</td>
                  <td>{wait(b.retryAfterSeconds, t)}</td>
                  <td className="text-end"><button className="btn btn-sm btn-outline-secondary" aria-label={`${t('security.unblockNamed')} ${b.email ?? b.ip ?? b.key}`} onClick={() => void unblock(b)}>{t('security.unblock')}</button></td>
                </tr>
              ))}
              {blocks && blocks.length === 0 && <tr><td colSpan={5} className="text-center text-body-secondary py-4">{t('security.none')}</td></tr>}
              {!blocks && !error && <tr><td colSpan={5} className="text-center text-body-secondary py-4">{t('security.loading')}</td></tr>}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
