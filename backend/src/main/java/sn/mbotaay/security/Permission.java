package sn.mbotaay.security;

/** Permissions fines, vérifiées par @PreAuthorize("hasAuthority('...')"). */
public enum Permission {
    MEMBER_READ,
    MEMBER_WRITE,
    TONTINE_READ,
    TONTINE_WRITE,
    PAYMENT_RECORD,     // enregistrer une cotisation
    PAYMENT_CONFIRM,    // rapprocher/confirmer un paiement mobile avec le relevé de l'opérateur
    PAYMENT_REVERSE,    // contrepasser un paiement (opération sensible)
    PAYOUT_MANAGE,      // planifier, soumettre, verser ou annuler une distribution
    PAYOUT_VALIDATE,    // valider (quatre yeux) ou contrepasser une distribution
    LEDGER_READ,
    DASHBOARD_READ,
    USER_MANAGE,
    ORG_SETTINGS,
    CHANGE_PASSWORD,    // changer son propre mot de passe (seule permission d'un jeton « mot de passe provisoire »)
    PENALTY_MANAGE,     // consulter les pénalités, recalculer, demander une exonération motivée
    PENALTY_VALIDATE,   // valider une pénalité, décider d'une exonération (autre personne que le demandeur)
    EXPENSE_MANAGE,     // enregistrer et consulter les dépenses
    EXPENSE_VALIDATE,   // valider/refuser une dépense ou la contrepasser
    LOAN_MANAGE,        // saisir les prêts et remboursements
    LOAN_VALIDATE,      // valider à quatre yeux et contrepasser
    SECURITY_SELF,      // gérer SA double authentification (refusée au jeton « mot de passe provisoire »)
    SELF_READ,          // un membre consulte ses propres données
    PLATFORM_MANAGE     // administration de la plateforme (propriétaire uniquement)
}
