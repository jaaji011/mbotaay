import { useLanguage } from '../lib/i18n'

export default function Placeholder({ title, phase }: { title: string; phase: string }) {
  const { t } = useLanguage()
  return (
    <div className="card border-0 shadow-sm">
      <div className="card-body text-center py-5">
        <i className="bi bi-hammer fs-1 text-body-secondary" />
        <h2 className="h5 mt-3">{title}</h2>
        <p className="text-body-secondary mb-0">{t('placeholder.bodyBefore')} {phase}. {t('placeholder.bodyAfter')}</p>
      </div>
    </div>
  )
}
