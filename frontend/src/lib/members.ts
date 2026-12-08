export type MemberStatus = 'ACTIVE' | 'SUSPENDED' | 'RESIGNED' | 'EXCLUDED' | 'ARCHIVED'

export interface Member {
  id: string
  memberNumber: string
  firstName: string
  lastName: string
  phone: string
  sex: 'F' | 'M' | null
  address: string | null
  profession: string | null
  category: string | null
  notes: string | null
  joinedOn: string
  status: MemberStatus
}

export interface MemberPage {
  content: Member[]
  totalElements: number
  page: number
  size: number
}

export interface MemberStats {
  byStatus: Record<MemberStatus, number>
  total: number
}

export interface MemberInput {
  firstName: string
  lastName: string
  phone: string
  sex: string
  address: string
  profession: string
  category: string
  joinedOn: string
  notes: string
}

export const STATUS_LABEL: Record<MemberStatus, string> = {
  ACTIVE: 'Actif',
  SUSPENDED: 'Suspendu',
  RESIGNED: 'Démissionnaire',
  EXCLUDED: 'Exclu',
  ARCHIVED: 'Archivé',
}

export const STATUS_BADGE: Record<MemberStatus, string> = {
  ACTIVE: 'success',
  SUSPENDED: 'warning',
  RESIGNED: 'secondary',
  EXCLUDED: 'danger',
  ARCHIVED: 'dark',
}

/** Statuts qui exigent un motif (aligné sur le backend). */
export const NEEDS_REASON: MemberStatus[] = ['SUSPENDED', 'RESIGNED', 'EXCLUDED']

export function allowedTargets(current: MemberStatus): MemberStatus[] {
  if (current === 'ARCHIVED') return ['ACTIVE']
  return (['ACTIVE', 'SUSPENDED', 'RESIGNED', 'EXCLUDED', 'ARCHIVED'] as MemberStatus[]).filter((s) => s !== current)
}

export const emptyInput: MemberInput = {
  firstName: '', lastName: '', phone: '', sex: '', address: '', profession: '', category: '', joinedOn: '', notes: '',
}

export function toInput(m: Member): MemberInput {
  return {
    firstName: m.firstName,
    lastName: m.lastName,
    phone: m.phone,
    sex: m.sex ?? '',
    address: m.address ?? '',
    profession: m.profession ?? '',
    category: m.category ?? '',
    joinedOn: m.joinedOn ?? '',
    notes: m.notes ?? '',
  }
}

/** Le backend attend null (pas "") pour les champs facultatifs vides. */
export function toPayload(i: MemberInput) {
  const opt = (v: string | null | undefined) => (v == null || v.trim() === '' ? null : v.trim())
  return {
    firstName: i.firstName.trim(),
    lastName: i.lastName.trim(),
    phone: i.phone.trim(),
    sex: opt(i.sex),
    address: opt(i.address),
    profession: opt(i.profession),
    category: opt(i.category),
    joinedOn: opt(i.joinedOn),
    notes: opt(i.notes),
  }
}
