import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage, type TranslationKey } from '../lib/i18n'

interface Block {
  kind: 'LOGIN' | 'TWO_FACTOR'
  key: string
  fullName: string
  email: string
  ip: string | null
  attempts: number
  lastAt: string
  retryAfterSeconds: number
}

const wait = (s: number, t: (key: TranslationKey) => string) => s < 90
  ? `${s} ${t('security.unit.seconds')}`
  : `${Math.ceil(s / 60)} ${t('security.unit.minutes')}`

/** Comptes de l'association temporairement bloqués après trop de tentatives (l'administrateur peut lever le blocage). */
export default function BlockedAccounts({ onFlash }: { onFlash: (m: string) => void }) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [blocks, setBlocks] = useState<Block[]>([])
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    api<Block[]>('/v1/security/blocks', {}, session?.token).then(setBlocks).catch(() => setBlocks([]))
  }, [session?.token])
  useEffect(() => { load() }, [load])

  async function unblock(b: Block) {
    setError(null)
    try {
      await api<void>('/v1/security/blocks/unblock', { method: 'POST', body: JSON.stringify({ kind: b.kind, key: b.key }) }, session?.token)
      onFlash(`${t('security.unblockedNamed')} ${b.fullName}.`)
      load()
    } catch (e) {
      setError(e instanceof Error ? e.message : t('security.unknownError'))
      load()
    }
  }

  if (blocks.length === 0 && !error) return null
  return (
    <div className="card border-0 shadow-sm border-start border-warning border-3" data-testid="blocked-accounts">
      <div className="card-header bg-transparent">
        <i className="bi bi-shield-exclamation text-warning me-2" />
        <strong>{t('security.accounts.title')}</strong>
        <span className="text-body-secondary small ms-2">{t('security.accounts.intro')}</span>
      </div>
      {error && <div role="alert" className="alert alert-danger py-2 m-3 mb-0">{error}</div>}
      <div className="table-responsive">
        <table className="table align-middle mb-0">
          <thead className="table-light"><tr><th>{t('security.account')}</th><th>{t('security.reason')}</th><th>{t('security.attempts')}</th><th>{t('security.liftsIn')}</th><th className="text-end">{t('security.action')}</th></tr></thead>
          <tbody>
            {blocks.map((b) => (
              <tr key={b.kind + b.key}>
                <td className="fw-medium">{b.fullName}<div className="small text-body-secondary">{b.email}</div></td>
                <td>{b.kind === 'LOGIN' ? <>{t('security.wrongPassword')}{b.ip && <div className="small text-body-secondary">{t('security.fromIp')} {b.ip}</div>}</> : t('security.wrongTwofactor')}</td>
                <td>{b.attempts}</td>
                <td>{wait(b.retryAfterSeconds, t)}</td>
                <td className="text-end"><button className="btn btn-sm btn-outline-secondary" aria-label={`${t('security.unblockNamed')} ${b.fullName}`} onClick={() => void unblock(b)}>{t('security.unblock')}</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="card-footer bg-transparent small text-body-secondary">
        {t('security.accounts.caution')}
      </div>
    </div>
  )
}
