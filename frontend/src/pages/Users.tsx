import { useCallback, useEffect, useState } from 'react'
import BlockedAccounts from '../components/BlockedAccounts'
import CredentialsModal from '../components/CredentialsModal'
import Modal from '../components/Modal'
import UserFormModal from '../components/UserFormModal'
import { api, type Role } from '../lib/api'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'
import { ASSIGNABLE, roleTranslationKey, type AppUser, type Credentials, type UserOptions } from '../lib/users'

type Dialog =
  | { kind: 'invite' }
  | { kind: 'role'; user: AppUser }
  | { kind: 'editInvitation'; user: AppUser }
  | { kind: 'reset'; user: AppUser }
  | { kind: 'cancelInvitation'; user: AppUser }
  | { kind: 'credentials'; credentials: Credentials; reason: 'created' | 'reset' }

export default function Users() {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [list, setList] = useState<AppUser[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [flash, setFlash] = useState<string | null>(null)
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [reload, setReload] = useState(0)
  const [emailEnabled, setEmailEnabled] = useState(false)
  const refresh = useCallback(() => setReload((n) => n + 1), [])

  useEffect(() => {
    let cancelled = false
    api<AppUser[]>('/v1/users', {}, session?.token)
      .then((l) => { if (!cancelled) { setList(l); setError(null) } })
      .catch((e: Error) => { if (!cancelled) setError(e.message) })
    return () => { cancelled = true }
  }, [reload, session?.token])

  useEffect(() => {
    let cancelled = false
    api<UserOptions>('/v1/users/options', {}, session?.token)
      .then((o) => { if (!cancelled) setEmailEnabled(o.emailEnabled) })
      .catch(() => { /* pas bloquant : on reste sur le mot de passe provisoire */ })
    return () => { cancelled = true }
  }, [session?.token])

  async function act(u: AppUser, path: string, message: string) {
    try {
      await api<AppUser>(`/v1/users/${u.id}/${path}`, { method: 'POST' }, session?.token)
      setFlash(message)
      refresh()
    } catch (err) {
      setError(err instanceof Error ? err.message : t('auth.unknownError'))
    }
  }

  async function toggle(u: AppUser) {
    const status = u.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
    try {
      await api<AppUser>(`/v1/users/${u.id}/status`, { method: 'POST', body: JSON.stringify({ status }) }, session?.token)
      setFlash(`${u.fullName} ${status === 'DISABLED' ? t('users.disabledNotice') : t('users.enabledNotice')}`)
      refresh()
    } catch (err) {
      setError(err instanceof Error ? err.message : t('auth.unknownError'))
    }
  }

  return (
    <div className="d-flex flex-column gap-3">
      {flash && (
        <div className="alert alert-success d-flex justify-content-between align-items-center py-2 mb-0" role="status">
          <span>{flash}</span><button className="btn-close" aria-label={t('ui.close')} onClick={() => setFlash(null)} />
        </div>
      )}
      {error && <div role="alert" className="alert alert-danger py-2 mb-0">{error}</div>}
      <BlockedAccounts onFlash={setFlash} />

      <div className="card border-0 shadow-sm">
        <div className="card-header bg-transparent d-flex justify-content-between align-items-center">
          <span className="text-body-secondary small">{t('users.intro')}</span>
          <button className="btn btn-primary btn-sm" onClick={() => setDialog({ kind: 'invite' })}>
            <i className="bi bi-person-plus me-1" />{t('users.createAccess')}
          </button>
        </div>
        <div className="table-responsive">
          <table className="table table-hover align-middle mb-0">
            <thead className="table-light">
              <tr><th>{t('users.name')}</th><th className="d-none d-md-table-cell">{t('users.phone')}</th><th>{t('users.role')}</th><th>{t('users.status')}</th><th className="text-end">{t('users.actions')}</th></tr>
            </thead>
            <tbody>
              {list?.map((u) => {
                const me = u.id === session?.userId
                const manageable = !me && (u.role === 'MEMBER' || ASSIGNABLE.includes(u.role))
                return (
                  <tr key={u.id}>
                    <td className="fw-medium">{u.fullName}{me && <span className="ms-2 badge text-bg-light">{t('users.you')}</span>}</td>
                    <td className="d-none d-md-table-cell">{u.phone}{u.email && <div className="small text-body-secondary">{u.email}</div>}</td>
                    <td>{t(roleTranslationKey(u.role, u.sex))}{u.memberName && <div className="small text-body-secondary">{t('users.memberFile')} {u.memberName}</div>}</td>
                    <td>
                      <span className={`badge text-bg-${u.status === 'ACTIVE' ? 'success' : 'secondary'}`}>{t(u.status === 'ACTIVE' ? 'users.active' : 'users.disabled')}</span>
                      {u.mustChangePassword && <span className="ms-1 badge text-bg-warning" title={t('users.temporaryPasswordTitle')}>{t('users.temporaryPassword')}</span>}
                      {u.invitationPending && <span className="ms-1 badge text-bg-info" title={t('users.invitationPendingTitle')}>{t('users.invitationPending')}</span>}
                    </td>
                    <td className="text-end text-nowrap">
                      {manageable && (
                        <>
                          {u.invitationPending && <button className="btn btn-sm btn-light me-1" title={t('users.editInvitation')}
                            aria-label={`${t('users.editInvitation')} ${u.fullName}`} onClick={() => setDialog({ kind: 'editInvitation', user: u })}>
                            <i className="bi bi-pencil" /></button>}
                          {u.invitationPending && emailEnabled && (
                            <button className="btn btn-sm btn-light me-1" title={t('users.resendInvitation')} aria-label={`${t('users.resendInvitation')} ${u.fullName}`} onClick={() => act(u, 'invite', `${t('users.invitationResent')} ${u.email}.`)}><i className="bi bi-envelope" /></button>
                          )}
                          {u.role === 'MEMBER' && u.invitationPending && <button className="btn btn-sm btn-light text-danger me-1"
                            title={t('users.cancelInvitation')} aria-label={`${t('users.cancelInvitation')} ${u.fullName}`}
                            onClick={() => setDialog({ kind: 'cancelInvitation', user: u })}><i className="bi bi-trash" /></button>}
                          {u.role !== 'MEMBER' && (
                            <button className="btn btn-sm btn-light me-1" title={t('users.changeRole')} aria-label={`${t('users.changeRole')} ${u.fullName}`} onClick={() => setDialog({ kind: 'role', user: u })}><i className="bi bi-person-gear" /></button>
                          )}
                          <button className="btn btn-sm btn-light me-1" title={t('users.disconnectAll')} aria-label={`${t('users.disconnectAll')} ${u.fullName}`} onClick={() => act(u, 'revoke-sessions', `${u.fullName} ${t('users.disconnected')}`)}><i className="bi bi-box-arrow-right" /></button>
                          <button className="btn btn-sm btn-light me-1" title={t('users.resetPassword')} aria-label={`${t('users.resetPassword')} ${u.fullName}`} onClick={() => setDialog({ kind: 'reset', user: u })}><i className="bi bi-key" /></button>
                          <button className={`btn btn-sm btn-light ${u.status === 'ACTIVE' ? 'text-danger' : 'text-success'}`}
                            title={t(u.status === 'ACTIVE' ? 'users.disable' : 'users.reactivate')}
                            aria-label={`${t(u.status === 'ACTIVE' ? 'users.disable' : 'users.reactivate')} ${u.fullName}`} onClick={() => toggle(u)}>
                            <i className={`bi ${u.status === 'ACTIVE' ? 'bi-slash-circle' : 'bi-check-circle'}`} />
                          </button>
                        </>
                      )}
                    </td>
                  </tr>
                )
              })}
              {!list && !error && <tr><td colSpan={5} className="text-center text-body-secondary py-4">{t('users.loading')}</td></tr>}
            </tbody>
          </table>
        </div>
        <div className="card-footer bg-transparent small text-body-secondary">
          <p className="mb-1">{t('users.accessImmediate')}</p>
          <p className="mb-0">{t('users.secondControl')}</p>
        </div>
      </div>

      {dialog?.kind === 'invite' && (
        <UserFormModal emailEnabled={emailEnabled} users={list ?? []} onClose={() => setDialog(null)} onCreated={(c) => { setDialog({ kind: 'credentials', credentials: c, reason: 'created' }); refresh() }} />
      )}
      {dialog?.kind === 'role' && (
        <RoleModal user={dialog.user} onClose={() => setDialog(null)} onSaved={(name) => { setDialog(null); setFlash(`${t('users.roleOf')} ${name} ${t('users.roleUpdated')}`); refresh() }} />
      )}
      {dialog?.kind === 'editInvitation' && <EditInvitationModal user={dialog.user} onClose={() => setDialog(null)}
        onSaved={() => { setDialog(null); setFlash(t('users.invitationUpdated')); refresh() }} />}
      {dialog?.kind === 'cancelInvitation' && <CancelInvitationModal user={dialog.user} onClose={() => setDialog(null)}
        onDone={() => { setDialog(null); setFlash(t('users.invitationCancelled')); refresh() }} />}
      {dialog?.kind === 'reset' && (
        <ResetModal user={dialog.user} onClose={() => setDialog(null)} onDone={(c) => { setDialog({ kind: 'credentials', credentials: c, reason: 'reset' }); refresh() }} />
      )}
      {dialog?.kind === 'credentials' && <CredentialsModal credentials={dialog.credentials} reason={dialog.reason} onClose={() => setDialog(null)} />}
    </div>
  )
}

function CancelInvitationModal({ user, onClose, onDone }: { user: AppUser; onClose: () => void; onDone: () => void }) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function cancel() {
    setBusy(true); setError('')
    try { await api(`/v1/users/${user.id}/invitation`, { method: 'DELETE' }, session?.token); onDone() }
    catch (err) { setError(err instanceof Error ? err.message : t('auth.unknownError')); setBusy(false) }
  }
  return <Modal size="md" title={t('users.cancelInvitation')} onClose={onClose}
    footer={<><button className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
      <button className="btn btn-danger" disabled={busy} onClick={() => void cancel()}>{t('users.cancelInvitation')}</button></>}>
    {error && <div className="alert alert-danger" role="alert">{error}</div>}
    <p className="mb-0"><strong>{user.fullName}</strong> · {t('users.cancelInvitationWarning')}</p>
  </Modal>
}

function EditInvitationModal({ user, onClose, onSaved }: { user: AppUser; onClose: () => void; onSaved: () => void }) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [fullName, setFullName] = useState(user.fullName)
  const [email, setEmail] = useState(user.email ?? '')
  const [phone, setPhone] = useState(user.phone ?? '')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function save() {
    setBusy(true); setError('')
    try {
      await api(`/v1/users/${user.id}/invitation`, { method: 'PUT', body: JSON.stringify({ fullName, email, phone }) }, session?.token)
      onSaved()
    } catch (err) { setError(err instanceof Error ? err.message : t('auth.unknownError')); setBusy(false) }
  }
  return <Modal size="md" title={t('users.editInvitation')} onClose={onClose}
    footer={<><button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
      <button type="submit" form="edit-invitation" className="btn btn-primary" disabled={busy}>{t('ui.save')}</button></>}>
    {error && <div role="alert" className="alert alert-danger">{error}</div>}
    <form id="edit-invitation" onSubmit={e => { e.preventDefault(); void save() }} className="d-flex flex-column gap-3">
      <div><label className="form-label" htmlFor="edit-name">{t('users.name')}</label>
        <input id="edit-name" className="form-control" value={fullName} onChange={e => setFullName(e.target.value)} maxLength={120} required /></div>
      <div><label className="form-label" htmlFor="edit-email">{t('users.email')}</label>
        <input id="edit-email" className="form-control" type="email" value={email} onChange={e => setEmail(e.target.value)} maxLength={200} required /></div>
      <div><label className="form-label" htmlFor="edit-phone">{t('users.phone')}</label>
        <input id="edit-phone" className="form-control" type="tel" value={phone} onChange={e => setPhone(e.target.value)} maxLength={25} required /></div>
      <p className="small text-body-secondary mb-0">{t('users.editInvitationHint')}</p>
    </form>
  </Modal>
}

function RoleModal({ user, onClose, onSaved }: { user: AppUser; onClose: () => void; onSaved: (name: string) => void }) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [role, setRole] = useState<Role>(user.role)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  async function save() {
    setBusy(true); setError(null)
    try {
      await api(`/v1/users/${user.id}/role`, { method: 'POST', body: JSON.stringify({ role }) }, session?.token)
      onSaved(user.fullName)
    } catch (err) { setError(err instanceof Error ? err.message : t('auth.unknownError')); setBusy(false) }
  }
  return (
    <Modal size="md" title={`${t('users.roleOf')} ${user.fullName}`} onClose={onClose}
      footer={<><button className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
        <button className="btn btn-primary" onClick={save} disabled={busy || role === user.role}>{t('ui.save')}</button></>}>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      <label className="form-label" htmlFor="r-role">{t('users.role')}</label>
      <select id="r-role" className="form-select" value={role} onChange={(e) => setRole(e.target.value as Role)}>
        {ASSIGNABLE.map((roleOption) => <option key={roleOption} value={roleOption}>{t(roleTranslationKey(roleOption))}</option>)}
      </select>
      <div className="form-text">{t('users.rolePermissionsHint')}</div>
    </Modal>
  )
}

function ResetModal({ user, onClose, onDone }: { user: AppUser; onClose: () => void; onDone: (c: Credentials) => void }) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  async function go() {
    setBusy(true); setError(null)
    try { onDone(await api<Credentials>(`/v1/users/${user.id}/reset-password`, { method: 'POST' }, session?.token)) }
    catch (err) { setError(err instanceof Error ? err.message : t('auth.unknownError')); setBusy(false) }
  }
  return (
    <Modal size="md" title={t('users.resetQuestion')} onClose={onClose}
      footer={<><button className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
        <button className="btn btn-danger" onClick={go} disabled={busy}>{t('users.reset')}</button></>}>
      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      <p className="mb-0">{t('users.resetEffectBefore')} <strong>{user.fullName}</strong> {t('users.resetEffectAfter')}</p>
    </Modal>
  )
}
