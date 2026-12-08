import { useState } from 'react'
import { api } from '../lib/api'
import { useAuth } from '../lib/auth'
import { downloadText, FIELD_LABEL, parseMembersFile, templateCsv, type ImportRow, type ParsedFile } from '../lib/importMembers'
import Modal from './Modal'
import { useLanguage } from '../lib/i18n'

interface ImportResult {
  dryRun: boolean
  total: number
  valid: number
  created: number
  errors: { line: number; message: string }[]
}

interface Props {
  onClose: () => void
  onImported: (created: number) => void
}

export default function ImportMembersModal({ onClose, onImported }: Props) {
  const { session } = useAuth()
  const { language, t } = useLanguage()
  const [parsed, setParsed] = useState<ParsedFile | null>(null)
  const [fileName, setFileName] = useState('')
  const [check, setCheck] = useState<ImportResult | null>(null)
  const [done, setDone] = useState<ImportResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function pick(file: File | undefined) {
    setParsed(null); setCheck(null); setDone(null); setError(null)
    if (!file) return
    setFileName(file.name)
    setBusy(true)
    try {
      const p = await parseMembersFile(file, language)
      setParsed(p)
      setCheck(await send(p.rows, true))
    } catch (err) {
      setError(err instanceof Error ? err.message : t('import.unreadable'))
    } finally {
      setBusy(false)
    }
  }

  function send(rows: ImportRow[], dryRun: boolean) {
    return api<ImportResult>('/v1/members/import', { method: 'POST', body: JSON.stringify({ rows, dryRun }) }, session?.token)
  }

  async function runImport() {
    if (!parsed) return
    setBusy(true)
    setError(null)
    try {
      const r = await send(parsed.rows, false)
      setDone(r)
      onImported(r.created)
    } catch (err) {
      setError(err instanceof Error ? err.message : t('import.unknownError'))
    } finally {
      setBusy(false)
    }
  }

  const report = done ?? check
  const errorLines = new Map((report?.errors ?? []).map((e) => [e.line, e.message]))

  return (
    <Modal
      size="xl"
      title={t('import.title')}
      onClose={onClose}
      footer={
        done ? (
          <button className="btn btn-primary" onClick={onClose}>{t('import.finish')}</button>
        ) : (
          <>
            <button className="btn btn-light" onClick={onClose}>{t('ui.cancel')}</button>
            <button className="btn btn-primary" disabled={busy || !check || check.valid === 0} onClick={runImport}>
              {busy ? t('import.processing') : check ? `${t('import.importCount')} ${check.valid} ${t('import.memberCount')}` : t('import.import')}
            </button>
          </>
        )
      }
    >
      {!done && (
        <div className="mb-3">
          <label className="form-label" htmlFor="imp-file">{t('import.file')}</label>
          <input id="imp-file" type="file" className="form-control" accept=".xlsx,.csv,.txt" onChange={(e) => pick(e.target.files?.[0])} />
          <div className="form-text">
            {t('import.required')} <strong>{[FIELD_LABEL.lastName[language], FIELD_LABEL.firstName[language], FIELD_LABEL.phone[language]].join(', ')}</strong>. {t('import.optional')} {[FIELD_LABEL.sex[language], FIELD_LABEL.address[language], FIELD_LABEL.profession[language], FIELD_LABEL.category[language], FIELD_LABEL.joinedOn[language], FIELD_LABEL.notes[language]].join(', ')}.{' '}
            <button type="button" className="btn btn-link btn-sm p-0 align-baseline" onClick={() => downloadText('modele-import-membres.csv', templateCsv(language))}>
              {t('import.downloadTemplate')}
            </button>
          </div>
        </div>
      )}

      {error && <div role="alert" className="alert alert-danger py-2">{error}</div>}
      {busy && !report && <div className="text-body-secondary">{t('import.reading')}</div>}

      {done && (
        <div className="alert alert-success">
          <i className="bi bi-check-circle me-2" />
          <strong>{done.created} {t('import.imported')}</strong>
          {done.errors.length > 0 && ` ${done.errors.length} ${t('import.ignored')}`}
        </div>
      )}

      {parsed && report && (
        <>
          {!done && (
            <div className={`alert ${report.errors.length ? 'alert-warning' : 'alert-success'} py-2`}>
              <strong>{fileName}</strong> : {report.total} {t('import.rows')}, <strong>{report.valid} {t('import.valid')}</strong>, {report.errors.length} {t('import.toFix')}
              {report.errors.length > 0 && ` ${t('import.invalidIgnored')}`}
              <div className="small mt-1">
                {t('import.recognized')} {parsed.recognized.map((f) => FIELD_LABEL[f][language]).join(', ')}
                {parsed.ignoredColumns.length > 0 && <> — {t('import.ignoredColumns')} {parsed.ignoredColumns.join(', ')}</>}
              </div>
            </div>
          )}
          <div className="table-responsive" style={{ maxHeight: 360 }}>
            <table className="table table-sm align-middle">
              <thead className="table-light sticky-top">
                <tr><th>{t('import.line')}</th><th>{t('member.name')}</th><th>{t('member.form.firstName')}</th><th>{t('member.phone')}</th><th>{t('member.sex')}</th><th>{t('member.category')}</th><th>{t('import.result')}</th></tr>
              </thead>
              <tbody>
                {parsed.rows.map((r) => {
                  const err = errorLines.get(r.line)
                  return (
                    <tr key={r.line} className={err ? 'table-danger' : ''}>
                      <td>{r.line}</td><td>{r.lastName}</td><td>{r.firstName}</td><td>{r.phone}</td><td>{r.sex === 'F' ? t('member.form.female') : r.sex === 'M' ? t('member.form.male') : r.sex}</td><td>{r.category}</td>
                      <td>{err ? <span className="text-danger small">{err}</span> : <i className="bi bi-check-lg text-success" />}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </>
      )}
    </Modal>
  )
}
