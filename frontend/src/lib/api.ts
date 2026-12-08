// Client API. Le jeton est gardé en mémoire + sessionStorage (effacé à la fermeture de l'onglet).
export type Role = 'PLATFORM_ADMIN' | 'ORG_ADMIN' | 'PRESIDENT' | 'TREASURER' | 'SECRETARY' | 'COLLECTOR' | 'MEMBER'
export type Sex = 'F' | 'M'
export type Permission = 'MEMBER_READ'|'MEMBER_WRITE'|'TONTINE_READ'|'TONTINE_WRITE'|'PAYMENT_RECORD'|'PAYMENT_CONFIRM'|'PAYMENT_REVERSE'|'PAYOUT_MANAGE'|'PAYOUT_VALIDATE'|'LEDGER_READ'|'DASHBOARD_READ'|'USER_MANAGE'|'ORG_SETTINGS'|'CHANGE_PASSWORD'|'PENALTY_MANAGE'|'PENALTY_VALIDATE'|'EXPENSE_MANAGE'|'EXPENSE_VALIDATE'|'LOAN_MANAGE'|'LOAN_VALIDATE'|'SECURITY_SELF'|'SELF_READ'|'PLATFORM_MANAGE'

export interface Session {
  token: string
  userId: string
  fullName: string
  sex?: Sex | null
  role: Role
  organizationId: string | null
  permissions?: Permission[]
  /** mot de passe provisoire : seul le changement de mot de passe est permis */
  mustChangePassword?: boolean
  /** rôle sensible dont l'accès reste limité à l'activation de la 2FA */
  twoFactorEnrollmentRequired?: boolean
}

const defaults: Record<Role, Permission[]> = {
  PLATFORM_ADMIN:['PLATFORM_MANAGE'], ORG_ADMIN:['MEMBER_READ','MEMBER_WRITE','TONTINE_READ','TONTINE_WRITE','PAYMENT_RECORD','PAYMENT_CONFIRM','PAYMENT_REVERSE','PAYOUT_MANAGE','PAYOUT_VALIDATE','LEDGER_READ','DASHBOARD_READ','USER_MANAGE','ORG_SETTINGS','PENALTY_MANAGE','PENALTY_VALIDATE','EXPENSE_MANAGE','EXPENSE_VALIDATE','LOAN_MANAGE','LOAN_VALIDATE'],
  PRESIDENT:['MEMBER_READ','TONTINE_READ','PAYMENT_CONFIRM','PAYMENT_REVERSE','PAYOUT_VALIDATE','LEDGER_READ','DASHBOARD_READ','PENALTY_MANAGE','PENALTY_VALIDATE','EXPENSE_MANAGE','EXPENSE_VALIDATE','LOAN_MANAGE','LOAN_VALIDATE'],
  TREASURER:['MEMBER_READ','TONTINE_READ','PAYMENT_RECORD','PAYMENT_CONFIRM','PAYOUT_MANAGE','LEDGER_READ','DASHBOARD_READ','PENALTY_MANAGE','EXPENSE_MANAGE','LOAN_MANAGE'],
  SECRETARY:['MEMBER_READ','MEMBER_WRITE','TONTINE_READ','DASHBOARD_READ'], COLLECTOR:['MEMBER_READ','TONTINE_READ','PAYMENT_RECORD'], MEMBER:['SELF_READ'],
}
export function hasPermission(session: Session | null | undefined, permission: Permission): boolean {
  if (!session) return false
  return session.permissions ? session.permissions.includes(permission) : defaults[session.role].includes(permission)
}
export function hasAnyPermission(session: Session | null | undefined, ...permissions: Permission[]): boolean {
  return permissions.some(p=>hasPermission(session,p))
}

const KEY = 'tontine.session'

export function loadSession(): Session | null {
  try {
    const raw = sessionStorage.getItem(KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as Session & { refreshToken?: string }
    // Nettoie les sessions écrites par les anciennes versions qui stockaient le jeton long côté JavaScript.
    if (Object.prototype.hasOwnProperty.call(parsed, 'refreshToken')) {
      delete parsed.refreshToken
      sessionStorage.setItem(KEY, JSON.stringify(parsed))
    }
    return parsed
  } catch {
    return null
  }
}

export function saveSession(s: Session | null) {
  try {
    if (s) sessionStorage.setItem(KEY, JSON.stringify(s))
    else sessionStorage.removeItem(KEY)
  } catch {
    /* stockage indisponible : la session reste en mémoire uniquement */
  }
}

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message)
  }
}

// Les règles métier du serveur sont encore en français. On traduit ici les
// réponses communes et stables, sans altérer les détails dynamiques inconnus.
function localizeApiMessage(message: string, status: number): string {
  let language = 'fr'
  try { if (localStorage.getItem('mbotaay-language') === 'wo') language = 'wo' } catch { /* langue par défaut */ }
  if (language === 'wo' && message.includes(' · ')) {
    return message.split(' · ').map(part => localizeApiMessage(part, status)).join(' · ')
  }
  const normalize = (value: string) => value.trim().replace(/\s+/g, ' ').replace(/[’‘]/g, "'").replace(/[.!?]+$/, '')
  const normalized = normalize(message)
  const common: Record<string, string> = {
    'Une erreur est survenue.': 'Am na njuumte.',
    'Le montant doit être positif.': 'Xaalis bi war na ëpp zéro.',
    'Numéro de téléphone invalide.': 'Nimero telefon bi baaxul.',
    "Un membre archivé n'est pas modifiable : restaurez-le d'abord.": 'Mëneesul soppi nit bu ñu archive; delloo ko ci nekkin actif njëkk.',
    'Un membre archivé ne peut être que restauré (statut actif).': 'Nit bu ñu archive mën nañu ko delloo rekk ci nekkin actif.',
    'Ce membre a des échéances impayées : soldez-les ou annulez-les avant ce changement.': 'Nit kii am na échéance yu feyuñu; feyal leen walla neenal leen bala ngay soppi nekkin bi.',
    'Un numéro de téléphone est déjà utilisé par un autre membre.': 'Nit ku beneen jëfandikoo na ba noppi nimero telefon bii.',
    'Identifiants invalides': 'Jokkoo yi baaxul.',
    'Mot de passe incorrect.': 'Baatu jàll bi baaxul.',
    'Code incorrect.': 'Koodu bi baaxul.',
    'Tontine introuvable': 'Tontine bi amul.',
    'Membre introuvable': 'Nit ki amul.',
    'Paiement introuvable': 'Fey gi amul.',
    'Fiche membre introuvable': 'Fichu nit ki amul.',
    'Accès refusé': 'Duggal bi ñu la ko tere.',
    'Données invalides': 'Xibaar yi baaxul.',
    'Corps de requête illisible ou invalide': 'Xibaar yi yónnee baaxul walla mënees leen a jàng.',
    "Conflit : cette donnée existe déjà ou n'est pas valide.": 'Jaxasoo na: xibaar bii am na ba noppi walla baaxul.',
    'Le membre a déjà ce statut.': 'Nit ki am na ba noppi nekkin bii.',
    'Un motif est obligatoire pour ce changement de statut.': 'War nga bind lu tax ngay soppi nekkin bi.',
    'Choisissez la tontine concernée.': 'Tànnal tontine bi aju ci.',
    'La tontine est clôturée.': 'Tontine bi tëju na.',
    'Ajoutez des participants avant de générer les échéances.': 'Yokk ay nit laata ngay sos échéance yi.',
    'Ajoutez des participants avant de tirer l’ordre de passage.': 'Yokk ay nit laata ngay tëral ordre bu nit yi.',
    "Ajoutez au moins un participant avant d'activer la tontine.": 'Yokk benn nit walla lu ëpp laata ngay doxal tontine bi.',
    'Cette tontine est clôturée.': 'Tontine bii tëju na.',
    'Cette tontine est en lecture seule : les échéances ont déjà été créées.': 'Tontine bii lu ñu sos ci échéance yi mëneesuko soppi.',
    'Cette tontine n’est pas active.': 'Tontine bii doxul.',
    "Cette tontine n'est pas active : on ne peut pas y enregistrer de paiement.": 'Tontine bii doxul: mëneesul bind fey ci.',
    'Les paiements ne sont disponibles que pour une tontine active.': 'Fey yi mën nañu leen def rekk ci tontine buy dox.',
    'Cette référence opérateur est déjà associée à un paiement.': 'Nimero opérateur bii lëkk na ba noppi ak fey gu beneen.',
    "Ce paiement n'est pas en attente de vérification.": 'Fey gii nekkul ci xaaru seet.',
    'La référence ne correspond pas à celle déclarée pour ce paiement.': 'Nimero bi méngoolul ak bi ñu bind ci fey gii.',
    'Cette référence est ambiguë : vérifiez les paiements avant le rapprochement.': 'Nimero bii leerul: seetal fey yi bala ngay boole leen.',
    'Un motif est obligatoire pour contrepasser un paiement.': 'War nga bind lu tax ngay dellu ci fey gii.',
    'Un paiement doit être contrepassé par une autre personne que son auteur.': 'Ku sosul fey gi rekk moo ko mën a dellu.',
    'Seul un paiement confirmé peut être contrepassé.': 'Fey bi ñu nangu rekk lañu mën a dellu.',
    'Cette échéance est déjà soldée ou annulée.': 'Echéance bii fey nañu ko ba pare walla neenal nañu ko.',
    'Cette tontine est en ordre automatique : utilisez le tirage au sort pour définir l’ordre.': 'Tontine bii am na ordre automatique: jëfandikool tirage au sort ngir tëral ko.',
    'Cette tontine est en ordre manuel : définissez l’ordre à la main.': 'Tontine bii am na ordre manuel: tëralal ordre bi ak loxo.',
    'Seule une tontine active peut planifier des distributions.': 'Tontine buy dox rekk lañu mën a tëral pey yi.',
    'Définissez d’abord l’ordre de passage de tous les participants.': 'Tëralal njëkk ordre bu nit ñépp.',
    'Générez d’abord les échéances : il n’y a aucun cycle à distribuer.': 'Sos njëkk échéance yi: amul cycle bu ñuy séddoo.',
    'Tous les cycles générés ont déjà une distribution.': 'Cycle yépp ñu sos am nañu pey.',
    "Rien n'a été collecté pour ce cycle.": 'Amul xaalis bu ñu jot ci cycle bii.',
    'Une distribution versée ne s’annule pas : contrepassez-la.': 'Pey bu ñu jox mëneesuko neenal: dellul ci.',
    'Seule une distribution versée peut être contrepassée.': 'Pey bu ñu jox rekk lañu mën a dellu.',
    'Le bénéficiaire n’est plus un membre actif : annulez cette distribution.': 'Ki waroon a jot nit ku doxatul: neenal pey bii.',
    'Choisissez le membre bénéficiaire du prêt.': 'Tànnal nit ki war a jot bor bi.',
    'Le bénéficiaire doit être un membre actif.': 'Ki war a jot xaalis bi war na nekk nit buy dox.',
    'Un financement externe ne peut pas désigner un membre.': 'Xaalis bu jóge biti mëneesuko jox benn nit bu tudd.',
    'Un financement sous forme de don n’a pas de remboursement prévu.': 'Xaalis bu ñu maye amul fey gu ñu tëral.',
    'Ce remboursement n’est plus en attente.': 'Fey gii nekkatul ci xaar.',
    'Le montant dépasse le solde restant': 'Xaalis bi ëpp na li des.',
    'Le solde du prêt a changé ; vérifiez le montant du remboursement.': 'Li des ci bor bi soppeeku na; seetal xaalis bi ngay fey.',
    'Seul un remboursement validé peut être contrepassé.': 'Fey bu ñu nangu rekk lañu mën a dellu.',
    'Seul un remboursement en attente peut être annulé.': 'Fey bu nekk ci xaar rekk lañu mën a neenal.',
    'Seul un prêt actif sans remboursement peut être contrepassé.': 'Bor buy dox te amul fey rekk lañu mën a dellu.',
    'Annulez ou contrepassez d’abord les remboursements de ce dossier.': 'Neenal walla dellul fey yi ci dosiye bii njëkk.',
    'Le montant a été recalculé': 'Xaalis bi ñu waññi nañu kowaat.',
    'La double authentification est déjà active.': 'Dugal ñaari baat yi dox nañu ba noppi.',
    'Commencez par générer un secret.': 'Tambali ci sos secret bi.',
    'La double authentification n’est pas active.': 'Dugal ñaari baat yi doxagul.',
    'La double authentification est obligatoire pour ce rôle.': 'Dugal ñaari baat yi war nañu ko ci rôl bii.',
    'Code incorrect. Vérifiez l’heure de votre téléphone et réessayez.': 'Koodu bi baaxul. Seetal waxtu telefon bi te jéemaat.',
    'Code invalide': 'Koodu bi baaxul.',
    'Ce lien est invalide ou a expiré. Demandez-en un nouveau.': 'Lëkkalekaay bii baaxul walla waxtoom jeex na. Laaj beneen.',
    'Cette pénalité n’est plus en attente de validation.': 'Pénalité bii nekkatul ci xaaru nangu.',
    'Aucune demande d’exonération n’est en attente pour cette pénalité.': 'Amul laaj jéggal buy xaar ci pénalité bii.',
    'Un motif d’au moins 5 caractères est obligatoire.': 'War nga bind lu am lu néew 5 araf.',
    'Une exonération doit être décidée par une autre personne que celle qui l’a demandée.': 'Ku laajul jéggal bi rekk moo ko mën a nangu walla bañ.',
    'Une exonération après application concerne une pénalité déjà appliquée.': 'Jéggal gannaaw jëfandikoo aju na ci pénalité bu ñu jëfandikoo ba noppi.',
    'Une demande d’exonération de cette pénalité attend déjà une décision.': 'Am na ba noppi laaj jéggal bu pénalité bii buy xaar ndogal.',
    'Cette demande a déjà été décidée.': 'Ndogal jàpp nañu ko ba noppi ci laaj bii.',
    'Le solde a changé et ne permet plus cette exonération. Rechargez la demande.': 'Solde bi soppeeku na te mëneesatul jéggal xaalis bii. Yebaat laaj bi.',
    'Seule une pénalité appliquée peut être encaissée.': 'Pénalité bu ñu jëfandikoo rekk lañu mën a jot xaalisam.',
    'Un encaissement est suspendu pendant l’examen d’une demande d’exonération.': 'Jot xaalis bi taxaw na ba ñu seet laaj jéggal bi.',
    'La référence de transaction mobile est obligatoire.': 'Nimero transaction mobile bi war na am.',
    'La référence de transaction de l’opérateur est obligatoire pour un paiement mobile.': 'Nimero transaction opérateur bi war na am ci fey mobile.',
    'Cet encaissement n’est pas en attente.': 'Jot xaalis bii nekkul ci xaar.',
    'La référence ne correspond pas à celle déclarée.': 'Nimero bi méngoolul ak bi ñu bind.',
    'Une confirmation doit provenir de l’opérateur ou d’un rapprochement': 'Nangu gi war na jóge ci opérateur walla rapprochement bi.',
    'Seul un encaissement confirmé peut être contrepassé.': 'Jot xaalis bu ñu nangu rekk lañu mën a dellu.',
    'La contrepassation doit être faite par une autre personne que l’auteur.': 'Ku sosul jot xaalis bi rekk moo ko mën a dellu.',
    'Passage impossible de « DRAFT » à « ACTIVE ».': 'Mëneesul jële tontine bi ci brouillon ba ci buy dox.',
    'Des échéances échues impayées ou partiellement payées restent à solder avant la clôture.': 'Echéance yi ñu waroon a fey te feyuñu walla fey nañu leen ci genn wàll, war nañu leen fey bala tontine bi tëj.',
    'Des paiements mobiles attendent leur vérification : confirmez-les ou rejetez-les avant la clôture.': 'Fey mobile yi di xaar seet: nangu leen walla bañ leen bala tontine bi tëj.',
    'Une distribution validée attend son versement : versez-la ou annulez-la avant la clôture.': 'Pey bu ñu nangu mi ngi xaar ñu ko jox: jox ko walla neenal ko bala tontine bi tëj.',
    'Un prêt ou financement de cette tontine reste à valider ou à solder avant la clôture.': 'Bor walla xaalis bu tontine bii des nañu ko nangu walla fey ba pare bala tontine bi tëj.',
    'Une dépense de cette tontine attend sa validation avant la clôture.': 'Dépense bu tontine bii mi ngi xaar nangu bala tontine bi tëj.',
    'Seule une tontine en brouillon peut être supprimée.': 'Tontine bu nekk ci brouillon rekk lañu mën a far.',
    'L’ordre de passage ne peut plus changer : des distributions ont déjà été planifiées. Annulez-les d’abord.': 'Mëneesatul soppi ordre bi: tëral nañu pey yi. Neenal leen njëkk.',
    'Seule une distribution planifiée peut être soumise à validation.': 'Pey bu ñu tëral rekk lañu mën a yónnee ngir nangu.',
    'Seule une distribution en attente de validation peut être validée.': 'Pey bu di xaar nangu rekk lañu mën a nangu.',
    'Seule une distribution validée peut être versée.': 'Pey bu ñu nangu rekk lañu mën a jox.',
    'Cette distribution est déjà annulée.': 'Neenal nañu pey bii ba noppi.',
    'Une tontine clôturée est en lecture seule.': 'Tontine bu tëju mëneesuko soppi.',
    'La date de clôture doit suivre la date de démarrage.': 'Bés bu tëj tontine bi war na topp bés bu tambali.',
    'Aucun participant : impossible de désigner un bénéficiaire.': 'Amul nit ku bokk; mëneesul tànn ki war a jot.',
    'Cette tontine est en ordre automatique : utilisez le tirage au sort, ou passez-la en ordre manuel.': 'Tontine bii am na ordre automatique: jëfandikool tirage au sort walla soppi ko ci ordre manuel.',
    'Cette tontine est en ordre manuel : définissez l’ordre à la main, ou passez-la en ordre automatique.': 'Tontine bii am na ordre manuel: tëralal ko ak loxo walla soppi ko ci ordre automatique.',
    'Contrôle à quatre yeux : la distribution doit être validée par une autre personne que celle qui l’a créée.': 'Kontrollu nit ñaar: ku sosul pey bi rekk moo ko mën a nangu.',
    'Un participant apparaît plusieurs fois dans l’ordre de passage.': 'Nit kenn feeñ na ñaari yoon ci ordre bi.',
    'L’ordre de passage doit contenir exactement tous les participants actifs.': 'Ordre bi war na am nit ñiy jëf yépp benn yoon.',
    'Fréquence libre : pas d’échéance automatique.': 'Fréquence libre: amul échéance bu automatik.',
    'L’abonnement de cette association est expiré ou inactif. Contactez le propriétaire de la plateforme pour le renouveler.': 'Abonnement bu association bii jeex na walla doxul. Jokkool ak boroom plateforme bi ngir yeesal ko.',
    'Réponse Wave Checkout incomplète.': 'Tontu Wave Checkout matul.',
    'Événement Wave invalide.': 'Xew-xew Wave bii baaxul.',
    'Événement Wave incomplet.': 'Xew-xew Wave bii matul.',
    'Le montant de la facture doit être supérieur à zéro.': 'Xaalis bu facture bi war na ëpp zéro.',
    'JWT_REFRESH_TTL_DAYS doit être entre 1 et 90.': 'JWT_REFRESH_TTL_DAYS war na nekk diggante 1 ak 90.',
    'Le cycle commence à 1': 'Cycle bi tambali na ci 1.',
    'Le mot de passe actuel est incorrect.': 'Baatu jàll bi léegi baaxul.',
    'must not be blank': 'Warul féeteef.',
    'must not be null': 'Warul nekk dara.',
    'must be greater than 0': 'War na ëpp zéro.',
    'must be greater than or equal to 0': 'War na tollook zéro walla ëpp ko.',
    'must be a well-formed email address': 'War na nekk email bu baax.',
    'ne doit pas être vide': 'Warul féeteef.',
    'ne doit pas être nul': 'Warul nekk dara.',
    'doit être positif': 'War na ëpp zéro.',
    'doit être supérieur à 0': 'War na ëpp zéro.',
    'Le montant à exonérer doit être positif': 'Xaalis bi ñuy jéggal war na ëpp zéro.',
    'doit être une adresse électronique bien formée': 'War na nekk email bu baax.',
    'Seul un membre actif peut avoir un accès.': 'Nit buy dox rekk lañu mën a may duggal.',
    'Ce membre a déjà un accès.': 'Nit kii am na ba noppi compte bu mën a dugg.',
    'Un compte existe déjà avec cet e-mail.': 'Compte bu am email bii am na ba noppi.',
    'Ce rôle ne peut pas être attribué : choisissez présidente, trésorière, secrétaire ou collecteur.': 'Mëneesul jox rôl bii; tànnal présidente, trésorière, secrétaire walla collecteur.',
    'Vous ne pouvez pas modifier votre propre compte ici : utilisez « Changer mon mot de passe ».': 'Mëneesul soppi sa compte fii; jëfandikool « Soppi baatu jàll bi ».',
    'Ce compte ne peut pas être modifié depuis cet écran.': 'Mëneesul soppi compte bii ci xët bii.',
    'Le compte d’un membre garde son rôle : désactivez-le plutôt.': 'Compte bu nit war na tëye rôlam; doxadil ko.',
    'Le nouveau mot de passe doit être différent de l’ancien.': 'Baatu jàll bu bees war na wuute ak bu yàgg bi.',
    'Cet utilisateur a déjà choisi son mot de passe.': 'Jëfandikukat bii tànn na ba noppi baatu jàllam.',
    'Ce compte n’utilise pas la double authentification.': 'Compte bii jëfandikoo wul dugal ñaari baat yi.',
    'Une invitation vient d’être envoyée : patientez une minute avant d’en envoyer une autre.': 'Yónnee nañu invitation bi léegi; xaar benn simili laata ngay yónnee beneen.',
    'La catégorie doit contenir de 2 à 80 caractères.': 'Kategori bi war na am 2 ba 80 araf.',
    'Le motif doit contenir de 2 à 500 caractères.': 'Mbir mi war na am 2 ba 500 araf.',
    'Choisissez la tontine dont la caisse sera débitée.': 'Tànnal tontine bu caisse bi ñuy jële xaalis.',
    'Une dépense générale ne doit pas désigner de tontine.': 'Dépense générale warul tudd tontine.',
    'Une tontine clôturée ne peut pas recevoir de nouvelle dépense.': 'Tontine bu tëju mëneesul yokk dépense bu bees.',
    'Une tontine clôturée ne peut plus débiter sa caisse.': 'Tontine bu tëju mëneesul jële xaalis ci caisse-am.',
    'La validation doit être faite par une autre personne que l’auteur.': 'Ku sosul bind bi rekk moo ko mën a nangu.',
    'Le refus doit être décidé par une autre personne que l’auteur.': 'Ku sosul bind bi rekk moo ko mën a bañ.',
    'Un motif de 5 à 500 caractères est obligatoire.': 'War nga bind lu am 5 ba 500 araf.',
    'Le nombre de cycles doit être compris entre 1 et 120.': 'Nimero cycle yi war na nekk diggante 1 ak 120.',
    'Cette facture ne peut pas être réglée par Wave.': 'Faktuur bii mëneesuko fey ak Wave.',
    'Cette facture n’est plus à régler.': 'Faktuur bii waratul a fey.',
    'Cette association n’est pas active.': 'Association bii doxul.',
    'Aucune association liée à ce compte.': 'Amul association bu lëkk ak compte bii.',
    'Association introuvable.': 'Association bii amul.',
    'Notification introuvable': 'Notification bii amul.',
    'Le reçu PDF est disponible après confirmation du paiement.': 'Reçu PDF bi mën nañu ko yeb gannaaw ba nangu fey gi.',
    'Impossible de générer le reçu PDF.': 'Mëneesul sos reçu PDF bi.',
    'Échéance introuvable': 'Echéance bii amul.',
    'Écriture comptable introuvable.': 'Bindu xaalis bi amul.',
    'Remboursement introuvable': 'Feyu bor bii amul.',
    'Dossier introuvable': 'Dosiye bii amul.',
    'Demande d’exonération introuvable': 'Laaj jéggal bii amul.',
    'Encaissement introuvable': 'Jot xaalis bii amul.',
    'Type de blocage inconnu.': 'Xeetu téye bii ñu xamul.',
    'Ce blocage n’existe plus.': 'Téye bii nekkatul.',
    'Seule l’administratrice de l’association peut modifier ces permissions.': 'Administratrice bu association bi rekk moo mën a soppi sañ-sañ yii.',
    'Fournissez une configuration complète des quatre rôles.': 'Joxal réglage bu matal ci rôl yu ñeent yi.',
    'Rôle ou permissions invalides.': 'Rôl walla sañ-sañ yi baaxul.',
    'Cette permission ne peut pas être attribuée à un rôle d’équipe.': 'Sañ-sañ bii mëneesuko jox rôl bu ekip.',
    'La configuration doit inclure tous les rôles d’équipe.': 'Réglage bi war na am rôl ekip yépp.',
    'La gestion des membres exige aussi le droit de les consulter.': 'Ngir saytu nit yi, war nga am itam sañ-sañu seet leen.',
    'La gestion des tontines exige aussi le droit de les consulter.': 'Ngir saytu tontine yi, war nga am itam sañ-sañu seet leen.',
    'La saisie des cotisations exige aussi le droit de consulter les tontines.': 'Ngir bind fey yi, war nga am itam sañ-sañu seet tontine yi.',
    'La gestion des distributions exige le droit de consulter les tontines.': 'Ngir saytu pey yi, war nga am sañ-sañu seet tontine yi.',
    'La planification des distributions exige le droit de modifier les tontines.': 'Ngir tëral pey yi, war nga am sañ-sañu soppi tontine yi.',
    'Le rapprochement des paiements exige l’accès au journal et aux tontines.': 'Ngir boole fey yi, war nga am sañ-sañu jàng journal bi ak tontine yi.',
    'Une tontine ne peut pas être choisie pour la caisse générale.': 'Mëneesul tànn tontine ci caisse générale.',
    'L’export dépasse 50 000 lignes. Réduisez la période ou choisissez une tontine.': 'Export bi ëpp 50 000 ligne. Wàññil diir bi walla tànn benn tontine.',
    'L’export Excel dépasse 50 000 lignes. Réduisez la période ou choisissez une tontine.': 'Export Excel bi ëpp 50 000 ligne. Wàññil diir bi walla tànn benn tontine.',
    'Le rapport PDF est limité à 2 000 lignes. Réduisez la période ou choisissez une tontine.': 'Rapport PDF bi dafa am limite 2 000 ligne. Wàññil diir bi walla tànn benn tontine.',
    'Impossible de générer le fichier Excel.': 'Mëneesul sos dencukaay Excel bi.',
    'Impossible de générer le rapport PDF.': 'Mëneesul sos rapport PDF bi.',
    'Le montant dépasse ce qu’il reste à payer': 'Xaalis bi ëpp na li des a fey.',
    'Une opération générale ne doit pas désigner de tontine.': 'Jëf ju aju ci mbooleem warul tudd tontine.',
    'Ce prêt n’accepte plus de remboursements.': 'Bor bii nanguwul fey yeneen.',
    'Ce prêt n’est plus actif.': 'Bor bii doxatul.',
    'Un prêt actif sans remboursement peut être contrepassé.': 'Bor buy dox te amul fey rekk lañu mën a dellu.',
    'Écriture du remboursement introuvable.': 'Bindu xaalis bu fey bor bi amul.',
    'Écriture initiale du prêt introuvable.': 'Bindu njëkk bu bor bi amul.',
    'Une tontine clôturée ne peut plus modifier ses fonds.': 'Tontine bu tëju mëneesul soppi xaalisam.',
    'Cette tontine contient déjà des données financières : elle ne peut pas être supprimée.': 'Tontine bii am na xibaaru xaalis; mëneesuko far.',
    'Seule une tontine en brouillon peut être supprimée. Clôturez-la pour la retirer de l’activité : son historique est conservé.': 'Tontine bu nekk ci brouillon rekk lañu mën a far. Tëjal ko ngir génne ko ci liste bi; taarix bi dina des.',
    'La date de clôture ne peut pas précéder la dernière échéance': 'Bés bu tëj tontine bi warul jiitu échéance bu mujj bi.',
    'La fréquence libre ne permet pas de générer des échéances automatiquement.': 'Fréquence libre mëneesuko jëfandikoo ngir sos échéance yi ci automatik.',
    'Le compte n’utilise pas la double authentification.': 'Compte bii jëfandikoo wul dugal ñaari baat yi.',
    'Ce forfait payant n’est pas disponible.': 'Forfait bii ñu fay jappul.',
    'Forfait introuvable.': 'Forfait bi amul.',
    'Le forfait d’essai ne peut pas être désactivé tant que l’inscription publique l’utilise.': 'Mëneesul dindi forfait essai bi, inscription bu bépp nit mi ngi koy jëfandikoo.',
    'L’envoi d’e-mails n’est pas configuré sur ce serveur.': 'Yónnee email ñu tëralul ko ci serveur bii.',
    'L’envoi d’e-mails n’est pas configuré sur ce serveur : remettez un mot de passe provisoire.': 'Yónnee email ñu tëralul ko ci serveur bii: dugalal baatu jàll bu jamono.',
    'L’e-mail n’a pas pu être envoyé. Vérifiez l’adresse et la configuration du serveur de messagerie.': 'Mëneesul yónnee email bi. Seetal aadaraas bi ak réglage email serveur bi.',
    'Les identifiants Twilio ne sont pas configurés.': 'Jokkoo Twilio yi ñu tëralul leen.',
    'Le membre n’a pas de numéro de téléphone.': 'Nit ki amul nimero telefon.',
    'Le numéro du membre n’est pas au format international E.164.': 'Nimero telefon bu nit ki nekkul ci format international E.164.',
    'Impossible de formater le modèle WhatsApp.': 'Mëneesul jubbanti modèle WhatsApp bi.',
    'Une facture existe déjà pour la période à venir.': 'Faktuur am na ba noppi ci diir bi ñuy ñëw.',
    'Une facture reste à régler pour cette association.': 'Am na faktuur bu association bii des a fey.',
    'La référence du paiement est obligatoire (200 caractères maximum).': 'Nimero fey bi war na am te amul ëpp 200 araf.',
    'Le service Wave est momentanément indisponible. Réessayez plus tard.': 'Servis Wave bi doxul léegi. Jéemaat ci kanam.',
    'Impossible de vérifier le checkout Wave. Réessayez plus tard.': 'Mëneesul seet checkout Wave bi. Jéemaat ci kanam.',
    'Le paiement Wave n’est pas configuré pour cet environnement.': 'Fey Wave ñu tëralul ko ci environnement bii.',
    'Le paiement Wave est reçu et sa confirmation est en cours.': 'Jot nañu fey Wave bi te nangu gi mi ngi dox.',
    'Une session Wave est encore en cours. Réactivez temporairement Wave pour en vérifier l’état.': 'Session Wave am na ba tey. Doxalal Wave tuuti ngir seet nekkinam.',
    'Une session Wave peut encore être payée ou attend sa confirmation. Réessayez après son expiration.': 'Mën nañu fey session Wave bi walla mi ngi xaar nangu. Jéemaat gannaaw ba waxtoom jeexee.',
    'Aucun résultat.': 'Amul lenn.',
    'Les valeurs d’une règle de pénalité ne peuvent pas être négatives.': 'Waal yi ci règle pénalité waruñu ëpp zéro.',
    'Session révoquée ou compte inactif': 'Session bi ñu tëj nañu ko walla compte bi doxul.',
    'Ce n’est pas un jeton de défi': 'Bii token défi la woonul.',
    'Un jeton de défi ne donne pas accès à l’API': 'Token défi bi mëneesuko jëfandikoo ngir dugg ci API.',
    'Des paiements mobiles de ce cycle attendent leur vérification.': 'Fey mobile yi ci cycle bii di xaar seet.',
    'Trop de tentatives.': 'Jéem yi bari nañu lool.',
    'Pénalité introuvable': 'Pénalité bii amul.',
    'Facture introuvable.': 'Faktuur bii amul.',
    'Seul un membre actif peut participer à une tontine.': 'Nit buy dox rekk moo mën a bokk ci tontine.',
    'Ce membre participe déjà à cette tontine.': 'Nit kii bokk na ba noppi ci tontine bii.',
    'Impossible de générer des échéances pour une tontine clôturée ou suspendue.': 'Mëneesul sos échéance ci tontine bu tëju walla taxaw.',
    'Les échéances automatiques exigent une fréquence régulière et un montant de cotisation fixe.': 'Echéance automatique soxla fréquence bu sax ak xaalis bu sax.',
    'Un montant de paiement est obligatoire.': 'War nga dugal xaalis bi.',
    'Secret Base32 invalide': 'Secret Base32 bi baaxul.',
    'Un motif est obligatoire.': 'War nga bind lu tax.',
    'Clé de chiffrement TOTP manquante ou trop courte (32 octets minimum).': 'Clé chiffrement TOTP amul walla dafa gàtt; war na am 32 octet.',
    'Secret illisible : clé de chiffrement différente ou donnée altérée': 'Secret bi mëneesul jàng: clé chiffrement wuute na walla xibaar bi soppiku na.',
    'Le fichier est vide.': 'Dencukaay bi féeteeful.',
    'Le téléchargement a échoué.': 'Yeb dencukaay bi antuwul.',
  }
  if (language === 'wo') {
    const translated = Object.entries(common).find(([source]) => normalize(source) === normalized)?.[1]
    if (translated) return translated
    const size = normalized.match(/^(?:size must be between (\d+) and (\d+)|la taille doit être comprise entre (\d+) et (\d+))$/i)
    if (size) return `Dayo bi war na nekk diggante ${size[1] ?? size[3]} ak ${size[2] ?? size[4]}.`
    const membersLimit = normalized.match(/^Le forfait « (.+) » autorise au maximum (\d+) membres non archivés\. Il y en a (\d+) et cette opération en ajouterait (\d+)$/)
    if (membersLimit) return `Forfait « ${membersLimit[1]} » may na maksimum ${membersLimit[2]} nit yu ñu archivewul. Am na ${membersLimit[3]}, te jëf bii dina yokk ${membersLimit[4]}.`
    const tontinesLimit = normalized.match(/^Le forfait « (.+) » autorise au maximum (\d+) tontines ouvertes\. La limite est atteinte$/)
    if (tontinesLimit) return `Forfait « ${tontinesLimit[1]} » may na maksimum ${tontinesLimit[2]} tontine yu ubbeeku. Limite bi jot na.`
    const rateLimit = normalized.match(/^Trop de tentatives\. Réessayez dans (\d+) (secondes|minutes)$/)
    if (rateLimit) return `Jéem yi bari nañu lool. Jéemaat ci ${rateLimit[1]} ${rateLimit[2] === 'minutes' ? 'simili' : 'sekond'}.`
    const funds = normalized.match(/^Fonds insuffisants \((.+) FCFA disponibles\)$/)
    if (funds) return `Xaalis yi doyul (${funds[1]} FCFA am na).`
    const payoutFunds = normalized.match(/^Solde de la tontine insuffisant pour ce versement \((.+) FCFA en caisse\)$/)
    if (payoutFunds) return `Xaalis ci tontine bi doyul ngir pey bii (${payoutFunds[1]} FCFA ci caisse).`
    const overBalance = normalized.match(/^Le montant dépasse le solde restant \((.+) FCFA\)$/)
    if (overBalance) return `Xaalis bi ëpp na li des (${overBalance[1]} FCFA).`
    const penaltyBalance = normalized.match(/^Le montant dépasse le reste à encaisser \((.+) FCFA\)$/)
    if (penaltyBalance) return `Xaalis bi ëpp na li des a jot (${penaltyBalance[1]} FCFA).`
    const exemptionBalance = normalized.match(/^Le montant dépasse le solde non encaissé pouvant être exonéré \((.+) FCFA\)$/)
    if (exemptionBalance) return `Xaalis bi ëpp na li des ci jéggal (${exemptionBalance[1]} FCFA).`
    const penaltyRecalculated = normalized.match(/^Le montant a été recalculé \((.+) FCFA\)\. Rechargez la liste avant de valider$/)
    if (penaltyRecalculated) return `Waññi nañu xaalis biwaat (${penaltyRecalculated[1]} FCFA). Yebaat liste bi bala ngay nangu.`
    const duplicatePhone = normalized.match(/^Ce numéro est déjà utilisé par (.+) \((M\d+)\)$/)
    if (duplicatePhone) return `Nit ku beneen jëfandikoo na nimero telefon bii: ${duplicatePhone[1]} (${duplicatePhone[2]}).`
    const cycleLimit = normalized.match(/^Trop d'échéances demandées d'un coup \(maximum (\d+)\)$/)
    if (cycleLimit) return `Echéance yi bari nañu lool ci benn yoon (maximum ${cycleLimit[1]}).`
    const payoutCycleIncomplete = normalized.match(/^Le cycle (\d+) n'est pas entièrement collecté : (\d+) cotisation\(s\) restent à encaisser \((.+) FCFA\)$/)
    if (payoutCycleIncomplete) return `Cycle ${payoutCycleIncomplete[1]} jotagul xaalis yépp: des nañu jot ${payoutCycleIncomplete[2]} cotisation (${payoutCycleIncomplete[3]} FCFA).`
    const maxPassword = normalized.match(/^Le nouveau mot de passe doit contenir au moins (\d+) caractères$/)
    if (maxPassword) return `Baatu jàll bu bees bi war na am lu néew ${maxPassword[1]} araf.`
    const dueDate = normalized.match(/^Les cycles demandés dépassent la date de fin de la tontine \(([^)]+)\)\. Réduisez leur nombre$/)
    if (dueDate) return `Cycle yi tànn ëpp nañu bés bu tontine bi jeex (${dueDate[1]}). Wàññil lim bi.`
    const tooManyAttempts = normalized.match(/^Trop de tentatives\. Réessayez dans (\d+) (secondes|minutes)$/)
    if (tooManyAttempts) return `Jéem yi bari nañu lool. Jéemaat ci ${tooManyAttempts[1]} ${tooManyAttempts[2] === 'minutes' ? 'simili' : 'sekond'}.`
    const twilioStatus = normalized.match(/^Twilio a refusé la demande \(HTTP (\d+)\)$/)
    if (twilioStatus) return `Twilio nanguwul laaj bi (HTTP ${twilioStatus[1]}).`
    const lockedFields = normalized.match(/^Des échéances existent déjà : on ne peut plus modifier (.+)$/)
    if (lockedFields) {
      const fields = lockedFields[1].replace(/\.$/, '').split(', ').map(field => ({
        'le type': 'xeetu tontine bi', 'la fréquence': 'fréquence bi', 'le montant de la cotisation': 'xaalis bu cotisation bi', 'la date de démarrage': 'bés bu tambali bi',
      }[field] ?? field)).join(', ')
      return `Échéance yi am nañu ba noppi; mëneesul soppi ${fields}.`
    }
    const transition = normalized.match(/^Passage impossible de « ([^»]+) » à « ([^»]+) »$/)
    if (transition) return `Mëneesul soppi nekkinu tontine bi ci ${transition[1]} ba ci ${transition[2]}.`
    if (normalized.startsWith('Le montant a été recalculé')) return 'Xaalis bi ñu waññi nañu ko waat. Yebaat liste bi bala ngay nangu.'
    if (normalized.startsWith('Le montant collecté a changé depuis la soumission')) return 'Xaalis bu ñu jot soppeeku na gannaaw yónnee bi. Neenal pey bii te tëralaat ko.'
    if (/^Un motif est obligatoire pour .+$/.test(normalized)) return 'War nga bind lu tax ngay def jëf bi.'
    if (normalized.startsWith('Cette tontine est en ordre automatique')) return 'Tontine bii am na ordre automatique: jëfandikool tirage au sort walla soppi ko ci ordre manuel.'
    if (normalized.startsWith('Cette tontine est en ordre manuel')) return 'Tontine bii am na ordre manuel: tëralal ko ak loxo walla soppi ko ci ordre automatique.'
    if (normalized.startsWith('La double authentification est déjà active')) return 'Dugal ñaari baat yi dox nañu ba noppi. Tàppal ko laata ngay soppi ko.'
    const tooMany = normalized.match(/^Trop d'échéances demandées d'un coup \(maximum (\d+)\)$/)
    if (tooMany) return `Echéance yi bari nañu lool ci benn yoon (maximum ${tooMany[1]}).`
  }
  if (status >= 500 && (normalized === 'Internal Server Error' || normalized === 'Erreur interne')) {
    return language === 'wo' ? 'Am na njuumte ci serwër bi. Jéemaat ci kanam.' : 'Erreur interne du serveur. Réessayez plus tard.'
  }
  return message
}

type TokenRefreshHandler = () => Promise<string | null>
let tokenRefreshHandler: TokenRefreshHandler | null = null
let pendingRefresh: Promise<string | null> | null = null

export function configureTokenRefresh(handler: TokenRefreshHandler | null) {
  tokenRefreshHandler = handler
  if (!handler) pendingRefresh = null
}

async function fetchWithRefresh(path: string, init: RequestInit, token?: string): Promise<Response> {
  const send = (accessToken?: string) => {
    const headers = new Headers(init.headers)
    if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json')
    if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
    else headers.delete('Authorization')
    return fetch(`/api${path}`, { ...init, headers })
  }

  let response = await send(token)
  if (response.status !== 401 || !token || !tokenRefreshHandler || path === '/v1/auth/refresh' || path === '/v1/auth/logout') {
    return response
  }

  if (!pendingRefresh) {
    const handler = tokenRefreshHandler
    pendingRefresh = handler().finally(() => { pendingRefresh = null })
  }
  const refreshed = await pendingRefresh
  if (refreshed) response = await send(refreshed)
  return response
}

export async function api<T>(path: string, init: RequestInit = {}, token?: string): Promise<T> {
  const res = await fetchWithRefresh(path, init, token)
  if (!res.ok) {
    let detail = 'Une erreur est survenue.'
    try {
      const p = await res.json()
      detail = p.errors ? Object.values(p.errors as Record<string, string>).join(' · ') : (p.detail ?? p.title ?? detail)
    } catch {
      /* corps non JSON */
    }
    throw new ApiError(res.status, localizeApiMessage(detail, res.status))
  }
  // 204 (ou toute réponse sans corps, comme le 202 de « mot de passe oublié ») : rien à lire
  const text = res.status === 204 ? '' : await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export async function downloadApiFile(path: string, filename: string, token?: string): Promise<void> {
  const response = await fetchWithRefresh(path, {}, token)
  if (!response.ok) {
    let detail = 'Le téléchargement a échoué.'
    try { const body = await response.json(); detail = body.detail ?? body.title ?? detail } catch { /* réponse non JSON */ }
    throw new ApiError(response.status, localizeApiMessage(detail, response.status))
  }
  const blob = await response.blob()
  const objectUrl = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = objectUrl; anchor.download = filename; anchor.click()
  URL.revokeObjectURL(objectUrl)
}

export const displayLocale = () => {
  try {
    return typeof localStorage !== 'undefined' && localStorage.getItem('mbotaay-language') === 'wo' ? 'wo-SN' : 'fr-FR'
  } catch {
    return 'fr-FR'
  }
}
export const formatNumber = (n: number) => new Intl.NumberFormat(displayLocale()).format(n)
export const fcfa = (n: number) => `${formatNumber(n)} FCFA`
