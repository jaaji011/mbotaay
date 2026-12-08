# Feuille de route

Légende : ✅ fait dans cette base · 🟡 schéma prêt, logique à écrire · ⬜ à faire

## Phase 1–4 — Analyse, conception, architecture (cette livraison)
- ✅ Architecture, décisions, diagrammes (`ARCHITECTURE.md`)
- ✅ Schéma PostgreSQL multi-tenant + RLS + grand livre immuable
- ✅ Squelette backend : sécurité JWT, contexte tenant, transactions RLS
- ✅ Cœur financier : paiement, confirmation, contrepassation, solde par tontine
- ✅ Calcul de pénalités (testé) et génération d'échéances
- ✅ Frontend : connexion, mise en page, tableau de bord de base
- ✅ Docker Compose, scripts de sauvegarde/restauration

## Phase 5 — API REST (prochaine étape recommandée)
- ✅ CRUD complet membres : création, modification, statuts avec motif (suspension, démission, exclusion), archivage/restauration sans suppression physique, recherche, filtres (statut, sexe, catégorie), tri, pagination, import Excel/CSV avec aperçu et rapport d'erreurs, détection des doublons de téléphone
- ✅ Modification/suppression d'une tontine selon son statut (cycle de vie, verrouillage de la structure, suppression des seuls brouillons vides)
- ✅ Bénéficiaires et tours : ordre de passage manuel/tirage au sort, planification par cycle, validation **à quatre yeux** (service + SQL), versement au grand livre, contrepassation
- ✅ Gestion des utilisateurs : invitation (présidente, trésorière, secrétaire, collecteur), mot de passe provisoire à changer à la première connexion, changement de rôle, désactivation, réinitialisation. Rend possible le second contrôle sur les tours
- ✅ Utilisateurs (suite) : invitation par e-mail avec lien à usage unique, mot de passe oublié, comptes « membre » reliés à une fiche avec écran « Mes cotisations », révocation immédiate des sessions (désactivation, rôle, mot de passe, « déconnecter partout »)
- ✅ Utilisateurs (sécurité) : limitation des tentatives par adresse IP (connexion, mot de passe oublié, réinitialisation, inscription, 2FA), double authentification TOTP avec codes de secours (activation par QR code, réinitialisation par l'administrateur), paiements, historique et tours dans « Mes cotisations »
- ✅ Limitation des tentatives : compteurs partagés entre instances (PostgreSQL, migration V10) et écran « Comptes temporairement bloqués » avec levée du blocage par l'administrateur
- ✅ Limitation des tentatives (suite) : page « Sécurité » du propriétaire de la plateforme (tous les blocages, y compris par adresse IP seule, avec levée) ; alerte e-mail au titulaire du compte quand ses tentatives sont bloquées (connexion et 2FA)
- ✅ Avances : un paiement supérieur au reste dû solde l'échéance visée, le trop-perçu est reporté sur les échéances suivantes du même membre (un reçu, une écriture comptable, répartition conservée et défaite à l'identique par une contrepassation)
- ✅ Avances : surplus conservé en crédit membre au-delà des échéances générées, application automatique lors des cycles futurs, affichage du crédit et contrepassation tracée (migration V19) ; écran de saisie des cotisations avec aperçu de la répartition
- ✅ Pénalités de retard : calcul automatique chaque nuit (tâche planifiée, migration V13) en **propositions**, validation (montant figé), exonération **motivée** avec accord d'une autre personne (quatre yeux, service + SQL), page « Pénalités », onglet « Pénalités » dans « Mes cotisations »
- ✅ Encaissement des pénalités : paiements partiels espèces/mobile money, rapprochement par référence, reçus, grand livre et contrepassation tracée
- ✅ Total des pénalités validées, encaissées et restant à encaisser au tableau de bord
- ✅ Pénalités (suite) : exonération partielle ou après application, décision à quatre yeux, recalcul du solde restant et notification durable dans l'espace membre
- ✅ Dépenses : saisie, validation à quatre yeux, contrôle du solde par caisse, inscription au grand livre et contrepassation
- ✅ Prêts aux membres, emprunts/dons externes, approbation à quatre yeux, remboursements partiels, refus et contrepassations
- ✅ Rapprochement manuel des paiements mobiles avec référence opérateur ; les références sont uniques sans distinction de casse et une référence historique ambiguë bloque le rapprochement ; journal filtrable et paginé ; soldes séparés espèces, banque et mobile money (comptes configurables pour dépenses et financements)
- ✅ Permissions personnalisables par association (table `role_permission`, audit, rôle par défaut comme base et application immédiate par le filtre d'authentification ; droits d'administration protégés)

## Phase 6 — Frontend
- ✅ Écrans membres, tontines, échéances (consultation et génération), cotisations (avec aperçu des avances), caisse et bénéficiaires
- ✅ Graphiques du tableau de bord : recouvrement, encaissements mensuels et performance par tontine
- ✅ Mode clair/sombre manuel mémorisé, adaptation des composants Bootstrap aux deux thèmes
- ✅ Couleur principale personnalisable par association, enregistrée en base et appliquée dans toute l’interface
- ✅ Recherche globale dans les membres, tontines et références financières, avec résultats limités aux droits et données de l’association
- ✅ Internationalisation français / wolof : écrans, import Excel/CSV, formats de dates/nombres et erreurs API courantes traduits ; vocabulaire harmonisé pour les échéances, les mots de passe et les rôles
- ⬜ Validation par un locuteur natif et contrôle visuel des parcours authentifiés dans les deux langues (compte de démonstration requis) ; les parcours publics connexion et inscription ont été vérifiés

## Phase 7 — Intégrations
- ✅ Reçus PDF téléchargeables pour les paiements confirmés, accessibles au membre concerné et aux personnes habilitées ; le reçu demeure disponible après contrepassation
- ✅ Export CSV du grand livre financier avec filtres actifs et limite de taille
- ✅ Rapport PDF paginé du grand livre avec totaux, plage et filtres actifs
- ✅ Export Excel `.xlsx` du grand livre avec filtres actifs, en-tête figé et filtre automatique
- ✅ Attestation PDF individuelle de situation des cotisations, accessible au membre lié à son compte
- ✅ Rappels in-app idempotents d'échéance, avec déduplication et interface `NotificationChannel`
- ✅ Consentement SMS/WhatsApp modifiable par le membre et appliqué avant toute livraison par ces canaux
- ✅ Adaptateurs Twilio SMS/WhatsApp, consentement vérifié, file durable avec reprises et configuration transmise par Docker Compose ; désactivés sans configuration
- ⬜ Configurer le compte Twilio et le modèle WhatsApp approuvé pour l’environnement de production
- ⬜ Paiement en ligne des cotisations et webhooks Wave / Orange Money / Free Money avec rapprochement automatique
  - Les paiements mobiles enregistrés par l’équipe restent en attente jusqu’au rapprochement manuel par référence. Le checkout Wave déjà livré concerne uniquement les factures SaaS ; il ne doit pas encaisser l’argent des associations sur le compte marchand de la plateforme.
  - Prérequis : choisir un prestataire et le modèle d’encaissement (compte marchand par association ou mandat explicite), obtenir les guides et identifiants de test, puis vérifier la signature officielle des webhooks. Orange Money Web Payment est réservé aux marchands inscrits.

## Phase 8 — SaaS
- ✅ Inscription publique : création d’une association, de son administratrice et d’un essai gratuit de 30 jours
- ✅ Factures d'abonnement générées sept jours avant l'échéance, demandes de factures par l'association, renouvellement planifié à la confirmation du paiement par la plateforme, expiration automatique et accès métier en lecture seule (migration V26)
- 🟡 Encaissement Wave : checkout, webhooks HMAC et rapprochement idempotent implémentés ; activer après ouverture du compte marchand, configuration des secrets et déploiement HTTPS
- ✅ Contrôle des limites du forfait à la création (membres, import en lot, tontines ; les archivés et clôturées ne consomment pas de quota)
- ✅ Tableau de bord propriétaire et édition du catalogue des forfaits : associations, états, abonnements et limites, sans données financières des associations

## Phase 9 — Production
- ✅ Jetons de renouvellement opaques en cookie `HttpOnly`, rotation à usage unique, révocation de famille en cas de rejeu et déconnexion par appareil (migration V24)
- ✅ 2FA obligatoire pour propriétaire plateforme, administratrice d'association et trésorière : accès API limité à la configuration jusqu'à l'activation (migration V25)
- ✅ Verrouillage durable après trois blocages temporaires en 30 jours, déblocage réservé au propriétaire de la plateforme
- ✅ Limitation des tentatives d’authentification en base partagée et limite de requêtes API par IP dans Nginx
- ✅ CSP renforcée et en-têtes `Permissions-Policy`, `X-Frame-Options`, `nosniff` et `Referrer-Policy`
- ✅ Revue des dépendances vulnérables à chaque pull request et mises à jour hebdomadaires npm, Maven, Docker et GitHub Actions (Dependabot)
- ⬜ HTTPS, sauvegardes chiffrées externalisées, supervision, test de restauration
- ⬜ Tests de charge et test d'intrusion
