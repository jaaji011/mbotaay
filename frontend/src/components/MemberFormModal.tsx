import { useState, type FormEvent } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { emptyInput, toInput, toPayload, type Member, type MemberInput } from '../lib/members'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

interface Props {
  member: Member | null // null = création
  categories: string[]
  onClose: () => void
  onSaved: (m: Member, created: boolean) => void
}

export default function MemberFormModal({ member, categories, onClose, onSaved }: Props) {
  const { session } = useAuth()
  const { t } = useLanguage()
  const [f, setF] = useState<MemberInput>(member ? toInput(member) : emptyInput)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof MemberInput) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const saved = await api<Member>(
        member ? `/v1/members/${member.id}` : '/v1/members',
        { method: member ? 'PUT' : 'POST', body: JSON.stringify(toPayload(f)) },
        session?.token,
      )
      onSaved(saved, !member)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Erreur inconnue')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal
      title={member ? `${t('member.form.edit')} ${member.firstName} ${member.lastName}` : t('member.form.new')}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
          <button type="submit" form="member-form" className="btn btn-primary" disabled={busy}>
            {busy ? t('ui.saving') : t('ui.save')}
          </button>
        </>
      }
    >
      <form id="member-form" onSubmit={submit} className="row g-3">
        {error && <div role="alert" className="alert alert-danger py-2 mb-0">{error}</div>}
        <div className="col-md-6">
          <label className="form-label" htmlFor="m-last">{t('member.name')} *</label>
          <input id="m-last" className="form-control" value={f.lastName} onChange={set('lastName')} maxLength={100} required autoFocus />
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="m-first">{t('member.form.firstName')} *</label>
          <input id="m-first" className="form-control" value={f.firstName} onChange={set('firstName')} maxLength={100} required />
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="m-phone">{t('member.phone')} *</label>
          <input id="m-phone" className="form-control" value={f.phone} onChange={set('phone')} placeholder="77 123 45 67" required />
          <div className="form-text">{t('member.form.phoneDuplicate')}</div>
        </div>
        <div className="col-md-3">
          <label className="form-label" htmlFor="m-sex">{t('member.sex')}</label>
          <select id="m-sex" className="form-select" value={f.sex} onChange={set('sex')}>
            <option value="">—</option>
            <option value="F">{t('member.form.female')}</option>
            <option value="M">{t('member.form.male')}</option>
          </select>
        </div>
        <div className="col-md-3">
          <label className="form-label" htmlFor="m-date">{t('member.form.joined')}</label>
          <input id="m-date" type="date" className="form-control" value={f.joinedOn} onChange={set('joinedOn')} />
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="m-cat">{t('member.category')}</label>
          <input id="m-cat" className="form-control" list="m-cats" value={f.category} onChange={set('category')} maxLength={100} />
          <datalist id="m-cats">{categories.map((c) => <option key={c} value={c} />)}</datalist>
        </div>
        <div className="col-md-6">
          <label className="form-label" htmlFor="m-prof">{t('member.form.profession')}</label>
          <input id="m-prof" className="form-control" value={f.profession} onChange={set('profession')} maxLength={100} />
        </div>
        <div className="col-12">
          <label className="form-label" htmlFor="m-addr">{t('member.form.address')}</label>
          <input id="m-addr" className="form-control" value={f.address} onChange={set('address')} maxLength={200} />
        </div>
        <div className="col-12">
          <label className="form-label" htmlFor="m-notes">{t('member.form.notes')}</label>
          <textarea id="m-notes" className="form-control" rows={2} value={f.notes} onChange={set('notes')} maxLength={1000} />
        </div>
      </form>
    </Modal>
  )
}
