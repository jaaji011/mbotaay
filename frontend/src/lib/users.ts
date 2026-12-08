import type { Role, Sex } from './api'
import type { TranslationKey } from './i18n'

export type UserStatus = 'ACTIVE' | 'DISABLED'

export interface AppUser {
  id: string
  fullName: string
  sex?: Sex | null
  email: string
  role: Role
  status: UserStatus
  /** mot de passe provisoire pas encore remplacé */
  mustChangePassword: boolean
  /** invité par e-mail, n'a pas encore choisi son mot de passe */
  invitationPending: boolean
  /** fiche membre reliée (comptes « membre ») */
  memberId: string | null
  memberName: string | null
  /** double authentification active */
  twoFactorEnabled: boolean
}

export interface Credentials {
  user: AppUser
  /** affiché une seule fois (remise à la main) ; absent quand un lien a été envoyé par e-mail */
  temporaryPassword: string | null
  invitationSent: boolean
}

export interface UserOptions {
  emailEnabled: boolean
}

/** Rôles d’équipe qu’une personne ayant les droits de gestion peut attribuer. */
export const ASSIGNABLE: Role[] = ['PRESIDENT', 'TREASURER', 'SECRETARY', 'COLLECTOR']

export const ROLE_TRANSLATION_KEY: Record<Role, TranslationKey> = {
  PLATFORM_ADMIN: 'permissions.role.platformAdmin', ORG_ADMIN: 'permissions.role.orgAdmin',
  PRESIDENT: 'permissions.role.president', TREASURER: 'permissions.role.treasurer',
  SECRETARY: 'permissions.role.secretary', COLLECTOR: 'permissions.role.collector', MEMBER: 'permissions.role.member',
}

export function roleTranslationKey(role: Role, sex?: Sex | null): TranslationKey {
  const gendered: Partial<Record<Role, { F: TranslationKey; M: TranslationKey }>> = {
    ORG_ADMIN: { F: 'permissions.role.orgAdmin.female', M: 'permissions.role.orgAdmin.male' },
    PRESIDENT: { F: 'permissions.role.president.female', M: 'permissions.role.president.male' },
    TREASURER: { F: 'permissions.role.treasurer.female', M: 'permissions.role.treasurer.male' },
    COLLECTOR: { F: 'permissions.role.collector.female', M: 'permissions.role.collector.male' },
  }
  return (sex && gendered[role]?.[sex]) || ROLE_TRANSLATION_KEY[role]
}

/** Mêmes règles que le serveur : 10 caractères minimum, différent de l'ancien. */
export function passwordProblem(current: string, next: string, confirm: string): string | null {
  if (next.length < 10) return 'Le nouveau mot de passe doit contenir au moins 10 caractères.'
  if (next === current) return "Le nouveau mot de passe doit être différent de l'ancien."
  if (next !== confirm) return 'La confirmation ne correspond pas au nouveau mot de passe.'
  return null
}
