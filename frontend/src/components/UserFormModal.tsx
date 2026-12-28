import { useEffect, useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import type { MemberPage } from '../lib/members'
import { useLanguage } from '../lib/i18n'
import { ASSIGNABLE, roleTranslationKey, type AppUser, type Credentials } from '../lib/users'
import type { Role } from '../lib/api'
import Modal from './Modal'

interface Props {
  /** l'envoi d'e-mails est-il configuré sur le serveur ? */
  emailEnabled: boolean
  /** comptes existants (pour ne plus proposer les membres qui ont déjà un accès) */
  users: AppUser[]
  onClose: () => void
  onCreated: (c: Credentials) => void
}

export default function UserFormModal({ emailEnabled, users, onClose, onCreated }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [kind, setKind] = useState<'team' | 'member'>('team')
  const [fullName, setFullName] = useState('')
  const [phone, setPhone] = useState('')
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('TREASURER')
  const [memberId, setMemberId] = useState('')
  const [byEmail, setByEmail] = useState(false)
  const [members, setMembers] = useState<MemberPage['content'] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (kind !== 'member' || members) return
    let cancelled = false
    api<MemberPage>('/v1/members?status=ACTIVE&size=200&sort=lastName', {}, session?.token)
      .then((p) => { if (!cancelled) setMembers(p.content) })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [kind, members, session?.token])

  const taken = new Set(users.map((u) => u.memberId).filter(Boolean))
  const candidates = (members ?? []).filter((m) => !taken.has(m.id))

  function pickMember(id: string) {
    setMemberId(id)
    const m = members?.find((x) => x.id === id)
    if (m) {
      if (!fullName) setFullName(`${m.firstName} ${m.lastName}`)
      setPhone(m.phone)
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    const body = {
      fullName: fullName.trim(),
      email: email.trim() || null,
      phone: phone.trim(),
      sendEmail: byEmail && email.trim() ? true : false,
      ...(kind === 'member' ? { memberId } : { role }),
    }
    try {
      onCreated(await api<Credentials>('/v1/users', { method: 'POST', body: JSON.stringify(body) }, session?.token))
    } catch (err) {
      setError(err instanceof Error ? err.message : t('auth.unknownError'))
      setBusy(false)
    }
  }

  return (
    <Modal
      size="md"
      title={t('users.createTitle')}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="user-form" className="btn btn-primary" disabled={busy || !email.trim() || (kind === 'member' && !memberId) || (byEmail && !email.trim())}>
            {busy ? t('users.creating') : byEmail ? t('users.sendInvitation') : t('users.create')}
          </button>
        </>
      }
    >
      <form id="user-form" onSubmit={submit}>
        {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}

        <div className="btn-group w-100 mb-3" role="group" aria-label={t('users.accessType')}>
          <button type="button" className={`btn ${kind === 'team' ? 'btn-primary' : 'btn-outline-primary'}`} onClick={() => setKind('team')}>{t('users.team')}</button>
          <button type="button" className={`btn ${kind === 'member' ? 'btn-primary' : 'btn-outline-primary'}`} onClick={() => setKind('member')}>{t('users.member')}</button>
        </div>

        {kind === 'member' && (
          <div className="mb-3">
            <label className="form-label" htmlFor="u-member">{t('users.memberFileRequired')}</label>
            <select id="u-member" className="form-select" value={memberId} onChange={(e) => pickMember(e.target.value)} required>
              <option value="">{members ? t('users.chooseMember') : t('users.loading')}</option>
              {candidates.map((m) => <option key={m.id} value={m.id}>{m.lastName} {m.firstName} — {m.memberNumber}</option>)}
            </select>
            {members && candidates.length === 0 && <div className="form-text">{t('users.allMembersHaveAccess')}</div>}
          </div>
        )}
        <div className="mb-3">
          <label className="form-label" htmlFor="u-name">{t('users.fullNameRequired')}</label>
          <input id="u-name" className="form-control" value={fullName} onChange={(e) => setFullName(e.target.value)} maxLength={120} required autoFocus />
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="u-phone">{t('users.phone')} *</label>
          <input id="u-phone" type="tel" inputMode="tel" autoComplete="tel" className="form-control" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="77 123 45 67" required />
          <div className="form-text">{t('users.whatsappLoginHint')}</div>
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="u-mail">{t('users.emailOptional')}</label>
          <input id="u-mail" type="email" className="form-control" value={email} onChange={(e) => { setEmail(e.target.value); if (!e.target.value.trim()) setByEmail(false) }} required autoComplete="email" />
          <div className="form-text">{t('users.emailLoginHint')}</div>
        </div>
        {kind === 'team' && (
          <div className="mb-3">
            <label className="form-label" htmlFor="u-role">{t('users.roleRequired')}</label>
            <select id="u-role" className="form-select" value={role} onChange={(e) => setRole(e.target.value as Role)}>
              {ASSIGNABLE.map((roleOption) => <option key={roleOption} value={roleOption}>{t(roleTranslationKey(roleOption))}</option>)}
            </select>
            <div className="form-text">{t('users.rolePermissionsHint')}</div>
          </div>
        )}

        {emailEnabled && email.trim() ? (
          <div className="form-check form-switch">
            <input id="u-byemail" className="form-check-input" type="checkbox" role="switch" checked={byEmail} onChange={(e) => setByEmail(e.target.checked)} />
            <label className="form-check-label" htmlFor="u-byemail">{t('users.sendEmail')}</label>
            <div className="form-text">
              {byEmail
                ? t('users.invitationPasswordHelp')
                : t('users.temporaryPasswordHelp')}
            </div>
          </div>
        ) : (
          <p className="small text-body-secondary mb-0">
            {t('users.temporaryPasswordHelp')}
          </p>
        )}
      </form>
    </Modal>
  )
}
