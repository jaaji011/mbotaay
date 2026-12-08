export type PayoutStatus = 'PLANNED' | 'PENDING_VALIDATION' | 'VALIDATED' | 'PAID' | 'CANCELLED'
export type PayoutAction = 'SUBMIT' | 'VALIDATE' | 'PAY' | 'CANCEL' | 'REVERSE'

export interface Participant {
  memberId: string
  memberNumber: string
  fullName: string
  phone: string
  rotationOrder: number | null
  status: 'ACTIVE' | 'LEFT'
}

export interface Rotation {
  mode: 'MANUAL' | 'AUTO'
  /** des distributions existent : l'ordre ne peut plus changer */
  locked: boolean
  participants: Participant[]
}

export interface Payout {
  id: string
  tontineId: string
  cycleNo: number
  beneficiaryMemberId: string
  beneficiaryName: string
  expectedXof: number
  distributedXof: number | null
  status: PayoutStatus
  createdByName: string
  validatedByName: string | null
  distributedAt: string | null
  createdAt: string
  /** actions autorisées pour l'utilisateur connecté (statut + droits + quatre yeux) */
  actions: PayoutAction[]
}

export const PAYOUT_LABEL: Record<PayoutStatus, string> = {
  PLANNED: 'Planifié',
  PENDING_VALIDATION: 'À valider',
  VALIDATED: 'Validé',
  PAID: 'Versé',
  CANCELLED: 'Annulé',
}
export const PAYOUT_BADGE: Record<PayoutStatus, string> = {
  PLANNED: 'secondary',
  PENDING_VALIDATION: 'warning',
  VALIDATED: 'info',
  PAID: 'success',
  CANCELLED: 'dark',
}
export const ACTION_LABEL: Record<PayoutAction, string> = {
  SUBMIT: 'Soumettre à validation',
  VALIDATE: 'Valider',
  PAY: 'Verser au bénéficiaire',
  CANCEL: 'Annuler',
  REVERSE: 'Contrepasser',
}
export const ACTION_ICON: Record<PayoutAction, string> = {
  SUBMIT: 'bi-send',
  VALIDATE: 'bi-check2-circle',
  PAY: 'bi-cash-coin',
  CANCEL: 'bi-x-circle',
  REVERSE: 'bi-arrow-counterclockwise',
}
/** Ces actions demandent un motif (tracé dans l'audit). */
export const NEEDS_REASON: PayoutAction[] = ['CANCEL', 'REVERSE']
export const ENDPOINT: Record<PayoutAction, string> = {
  SUBMIT: 'submit', VALIDATE: 'validate', PAY: 'pay', CANCEL: 'cancel', REVERSE: 'reverse',
}

/** Qui peut planifier les tours (PAYOUT_MANAGE). */
export const PAYOUT_MANAGERS = ['ORG_ADMIN', 'TREASURER']

/** Déplace l'élément `from` à la position `to` (copie, l'original n'est pas modifié). */
export function move<T>(list: T[], from: number, to: number): T[] {
  if (to < 0 || to >= list.length || from === to) return list
  const copy = list.slice()
  const [item] = copy.splice(from, 1)
  copy.splice(to, 0, item)
  return copy
}
