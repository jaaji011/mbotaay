export type PenaltyStatus = 'PROPOSED' | 'APPLIED' | 'EXEMPTION_REQUESTED' | 'EXEMPTED'

export interface Penalty {
  id: string
  tontineId: string
  tontineName: string
  memberId: string
  memberName: string
  cycleNo: number
  dueDate: string
  lateDays: number
  amountXof: number
  status: PenaltyStatus
  calculatedOn: string
  validatedAt: string | null
  exemptionReason: string | null
  exemptionRequestedBy: string | null
  exemptionRequestedByName: string | null
  exemptionRequestedAt: string | null
  paidXof: number
  waivedXof: number
  remainingXof: number
  pendingExemptionAmountXof: number
}

export interface PenaltyRun { skipped: boolean; created: number; refreshed: number }

export const PENALTY_LABEL: Record<PenaltyStatus, string> = {
  PROPOSED: 'Proposée',
  APPLIED: 'Appliquée',
  EXEMPTION_REQUESTED: 'Exonération demandée',
  EXEMPTED: 'Exonérée',
}

export const PENALTY_BADGE: Record<PenaltyStatus, string> = {
  PROPOSED: 'warning',
  APPLIED: 'danger',
  EXEMPTION_REQUESTED: 'info',
  EXEMPTED: 'success',
}

/** Rôles qui proposent / demandent une exonération. */
export const PENALTY_MANAGERS = ['ORG_ADMIN', 'PRESIDENT', 'TREASURER']
/** Rôles qui valident une pénalité ou décident d'une exonération (second regard). */
export const PENALTY_VALIDATORS = ['ORG_ADMIN', 'PRESIDENT']
