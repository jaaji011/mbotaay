import { displayLocale } from './api'

export type TontineStatus = 'DRAFT' | 'ACTIVE' | 'SUSPENDED' | 'CLOSED'
export type TontineType = 'ROTATIVE' | 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'SAVINGS' | 'FIXED' | 'VARIABLE' | 'SPECIAL' | 'MIXED'
export type Frequency = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY' | 'FREE'
export type RotationMode = 'MANUAL' | 'AUTO'

export interface PenaltyRule {
  type: 'FIXED' | 'PERCENT'
  /** FIXED : montant en FCFA. PERCENT : points de base (100 = 1 %). */
  value: number
  period: 'ONCE' | 'DAILY' | 'WEEKLY'
  graceDays: number
  maxPeriods: number
}

export interface Tontine {
  id: string
  name: string
  description: string | null
  type: TontineType
  frequency: Frequency
  contributionAmountXof: number | null
  startDate: string
  endDate: string | null
  status: TontineStatus
  rotationMode: RotationMode
  penaltyRule: PenaltyRule | null
  rules: string | null
  participants: number
  installments: number
  /** type, fréquence, montant et date de démarrage ne sont plus modifiables */
  structureLocked: boolean
  /** brouillon sans aucune donnée financière */
  deletable: boolean
  nextStatuses: TontineStatus[]
}

export const STATUS_LABEL: Record<TontineStatus, string> = {
  DRAFT: 'Brouillon',
  ACTIVE: 'Active',
  SUSPENDED: 'Suspendue',
  CLOSED: 'Clôturée',
}
export const STATUS_BADGE: Record<TontineStatus, string> = {
  DRAFT: 'secondary',
  ACTIVE: 'success',
  SUSPENDED: 'warning',
  CLOSED: 'dark',
}
/** Libellé de l'action qui mène à ce statut (plus parlant que le nom du statut). */
export const ACTION_LABEL: Record<TontineStatus, string> = {
  DRAFT: 'Remettre en brouillon',
  ACTIVE: 'Activer',
  SUSPENDED: 'Suspendre',
  CLOSED: 'Clôturer',
}
export const NEEDS_REASON: TontineStatus[] = ['SUSPENDED', 'CLOSED']

export const TYPE_LABEL: Record<TontineType, string> = {
  ROTATIVE: 'Rotative',
  DAILY: 'Journalière',
  WEEKLY: 'Hebdomadaire',
  MONTHLY: 'Mensuelle',
  SAVINGS: "Épargne",
  FIXED: 'Fixe',
  VARIABLE: 'Variable',
  SPECIAL: 'Spéciale',
  MIXED: 'Mixte',
}
export const FREQUENCY_LABEL: Record<Frequency, string> = {
  DAILY: 'Quotidienne',
  WEEKLY: 'Hebdomadaire',
  MONTHLY: 'Mensuelle',
  YEARLY: 'Annuelle',
  FREE: 'Libre',
}
export const PERIOD_LABEL: Record<PenaltyRule['period'], string> = {
  ONCE: 'une seule fois',
  DAILY: 'par jour de retard',
  WEEKLY: 'par semaine de retard entamée',
}

/** Valeurs du formulaire (tout en texte, converti à l'envoi). */
export interface TontineInput {
  name: string
  description: string
  type: TontineType
  frequency: Frequency
  amount: string
  startDate: string
  endDate: string
  rotationMode: RotationMode
  penaltyOn: boolean
  penaltyType: 'FIXED' | 'PERCENT'
  /** FCFA, ou pourcentage (ex. 5 ou 2,5) quand penaltyType = PERCENT */
  penaltyValue: string
  penaltyPeriod: PenaltyRule['period']
  penaltyGrace: string
  penaltyMax: string
  rules: string
}

export const emptyInput: TontineInput = {
  name: '', description: '', type: 'ROTATIVE', frequency: 'MONTHLY', amount: '', startDate: '', endDate: '',
  rotationMode: 'MANUAL', penaltyOn: false, penaltyType: 'FIXED', penaltyValue: '', penaltyPeriod: 'ONCE',
  penaltyGrace: '0', penaltyMax: '0', rules: '',
}

export function toInput(t: Tontine): TontineInput {
  const p = t.penaltyRule
  return {
    name: t.name,
    description: t.description ?? '',
    type: t.type,
    frequency: t.frequency,
    amount: t.contributionAmountXof === null ? '' : String(t.contributionAmountXof),
    startDate: t.startDate,
    endDate: t.endDate ?? '',
    rotationMode: t.rotationMode,
    penaltyOn: p !== null,
    penaltyType: p?.type ?? 'FIXED',
    penaltyValue: p ? (p.type === 'PERCENT' ? String(p.value / 100) : String(p.value)) : '',
    penaltyPeriod: p?.period ?? 'ONCE',
    penaltyGrace: String(p?.graceDays ?? 0),
    penaltyMax: String(p?.maxPeriods ?? 0),
    rules: t.rules ?? '',
  }
}

const nonNegInt = (s: string) => {
  const n = Number(s.replace(',', '.'))
  return Number.isFinite(n) && n >= 0 ? Math.round(n) : 0
}

/** Retourne le corps de la requête, ou un message d'erreur de saisie. */
export function toPayload(i: TontineInput): { body: Record<string, unknown> } | { error: string } {
  const amount = i.amount.trim() === '' ? null : Math.round(Number(i.amount.replace(/\s/g, '').replace(',', '.')))
  if (amount !== null && (!Number.isFinite(amount) || amount <= 0)) return { error: 'Le montant de la cotisation doit être un nombre positif.' }
  if (amount === null && i.frequency !== 'FREE' && i.type !== 'VARIABLE')
    return { error: 'Indiquez le montant de la cotisation (laissez vide uniquement pour une cotisation variable ou une fréquence libre).' }
  let penaltyRule: PenaltyRule | null = null
  if (i.penaltyOn) {
    const raw = Number(i.penaltyValue.replace(',', '.'))
    if (!Number.isFinite(raw) || raw <= 0) return { error: 'La pénalité doit avoir une valeur positive.' }
    penaltyRule = {
      type: i.penaltyType,
      value: i.penaltyType === 'PERCENT' ? Math.round(raw * 100) : Math.round(raw),
      period: i.penaltyPeriod,
      graceDays: nonNegInt(i.penaltyGrace),
      maxPeriods: nonNegInt(i.penaltyMax),
    }
  }
  const opt = (v: string) => (v.trim() === '' ? null : v.trim())
  return {
    body: {
      name: i.name.trim(),
      description: opt(i.description),
      type: i.type,
      frequency: i.frequency,
      contributionAmountXof: amount,
      startDate: i.startDate,
      endDate: opt(i.endDate),
      rotationMode: i.rotationMode,
      penaltyRule,
      rules: opt(i.rules),
    },
  }
}

export function penaltySummary(p: PenaltyRule | null): string {
  if (!p) return 'Aucune pénalité'
  const v = p.type === 'PERCENT' ? `${new Intl.NumberFormat(displayLocale()).format(p.value / 100)} %` : `${new Intl.NumberFormat(displayLocale()).format(p.value)} FCFA`
  const grace = p.graceDays > 0 ? `, après ${p.graceDays} j de tolérance` : ''
  const max = p.maxPeriods > 0 ? `, plafonnée à ${p.maxPeriods} période(s)` : ''
  return `${v} ${PERIOD_LABEL[p.period]}${grace}${max}`
}
