# Mbotaay

Plateforme SaaS multi-organisations de gestion de tontines (associations et groupements de femmes, Sénégal). Devise : FCFA (XOF).

Stack : Java 21 · Spring Boot 3 · PostgreSQL 16 (Row Level Security) · React 18 · TypeScript · Bootstrap 5 · Docker.

> Lisez d'abord [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) et [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Structure

```
backend/     API Spring Boot (migrations Flyway dans src/main/resources/db/migration)
frontend/    Application React + Vite
db/init/     Création du rôle PostgreSQL applicatif (non propriétaire)
scripts/     Sauvegarde et restauration
docs/        Architecture, feuille de route
```

## Démarrage rapide (Docker)

```bash
cp .env.example .env
# Éditez .env : mots de passe et JWT_SECRET (openssl rand -base64 48)
docker compose up --build
```

- Application : http://localhost:8080 (port modifiable avec `WEB_PORT` dans `.env`)
- PostgreSQL (accès local, optionnel) : `localhost:5433` (modifiable avec `DB_HOST_PORT`)
- Documentation API (Swagger) : http://localhost:8080/api/swagger-ui.html
- Un compte propriétaire de plateforme est créé au premier démarrage avec `PLATFORM_ADMIN_EMAIL` / `PLATFORM_ADMIN_PASSWORD`.

## Premier essai de l'API

```bash
# 1. Créer une association et son administrateur
curl -X POST localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' -d '{
  "organizationName":"Association Jam Ak Salam","adminFullName":"Awa Diop",
  "email":"awa@example.sn","password":"MotDePasse#2026"}'

# 2. Se connecter
curl -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' -d '{
  "email":"awa@example.sn","password":"MotDePasse#2026"}'
```

## Développement local

```bash
# Base de données seule
docker compose up db
# Backend (Java 21, Maven)
cd backend && mvn spring-boot:run
# Frontend
cd frontend && npm install && npm run dev      # http://localhost:5173
# Tests (les tests d'intégration utilisent Testcontainers, Docker requis)
cd backend && mvn verify
```

## Protection HTTP

- Nginx applique une limite de 30 requêtes API/s par adresse source, avec une rafale maximale de 60 ; les requêtes excédentaires reçoivent HTTP 429.
- Les routes d’authentification ont en plus des compteurs anti-brute-force partagés en PostgreSQL.
- GitHub Actions vérifie les changements de dépendances dans chaque pull request (seuil élevé) ; Dependabot propose chaque semaine les mises à jour npm, Maven, Docker et des workflows GitHub. Activez le graphe des dépendances et les alertes Dependabot dans les paramètres **Security** du dépôt GitHub pour recevoir aussi les alertes sur les dépendances déjà présentes.
- La CSP n’autorise que les scripts de même origine ; les styles en attribut restent permis pour les styles dynamiques de l’interface. Les objets et cadres sont interdits.

## Membres : points à connaître

- Aucune suppression physique : un membre qui part est **suspendu, démissionnaire, exclu ou archivé** (restaurable). Les archivés sont masqués par défaut.
- Suspension, démission et exclusion exigent un **motif** (journalisé). Démission, exclusion et archivage sont refusées tant que le membre a des **échéances impayées**.
- Le téléphone est normalisé (`77 123 45 67` = `+221771234567`) et **unique** dans l'association.
- **Import** : fichier `.xlsx` ou `.csv` (modèle téléchargeable depuis l'écran), 1 000 lignes maximum. L'aperçu valide chaque ligne avant import ; les lignes en erreur sont ignorées et listées.

## Forfaits et quotas SaaS

- L’inscription crée un essai gratuit de 30 jours (forfait `TRIAL`).
- Le propriétaire de la plateforme peut ajuster le catalogue (nom, prix, limites et état) depuis le tableau de bord. Les nouveaux prix sont figés sur les factures émises ensuite.
- L’ajout d’un membre, l’import en lot et la création d’une tontine vérifient le forfait en cours. Les membres archivés et les tontines clôturées ne consomment pas de quota.
- Une opération qui dépasserait le plafond est refusée avant son enregistrement. Les vérifications verrouillent l’abonnement de l’association pendant la création pour éviter les dépassements par requêtes concurrentes.
- Une facture peut être demandée depuis **Mon compte** ; les forfaits payants actifs reçoivent automatiquement une facture sept jours avant l'échéance. Le propriétaire enregistre la référence après vérification du paiement hors application, ce qui planifie automatiquement la nouvelle période. Les abonnements expirent automatiquement ; les données restent consultables et les écritures métier sont bloquées jusqu'au renouvellement.
- Le paiement en ligne des factures d'abonnement est préparé avec Wave Checkout : la confirmation n'est faite qu'après un webhook signé, rapproché de la facture et dédupliqué. L'intégration reste désactivée tant que le compte marchand Wave, la clé API, le secret webhook et une URL publique HTTPS ne sont pas configurés. Les paiements manuels restent disponibles ; les prix du catalogue sont à valider avant ouverture commerciale.

## Tontines : cycle de vie

- Statuts : `DRAFT → ACTIVE ↔ SUSPENDED → CLOSED` (clôture définitive, lecture seule). Un motif est exigé pour suspendre ou clôturer.
- Activation : au moins un participant actif. Paiements : uniquement sur une tontine active.
- Dès que des échéances existent, type, fréquence, montant et date de démarrage sont verrouillés.
- Clôture refusée tant qu'une échéance échue est impayée/partielle ou qu'un paiement attend vérification ; les échéances à venir non payées sont annulées (jamais supprimées).
- Suppression : uniquement un brouillon sans aucune donnée financière (migration `V5`) ; sinon on clôture.
- Écriture réservée au rôle ORG_ADMIN.

## Bénéficiaires et tours

- **Ordre de passage** : manuel (liste complète des participants dans l'ordre voulu) ou automatique (tirage au sort, tracé dans l'audit). Il est verrouillé dès qu'un tour non annulé existe. Bénéficiaire du cycle *n* = *n*-ième de l'ordre, on recommence au premier après le dernier.
- **Cycle d'un tour** : planifié → soumis → validé → versé (ou annulé). Soumission possible seulement quand le pot du cycle est entièrement collecté et sans paiement mobile en attente.
- **Quatre yeux** : celui qui crée un tour ne peut pas le valider (service + contrainte SQL). Droits : `PAYOUT_MANAGE` (administrateur, trésorière) planifie, soumet, verse, annule ; `PAYOUT_VALIDATE` (administrateur, présidente) valide et contrepasse.
- **Versement** : écriture de sortie au grand livre, refusée si la caisse de la tontine est insuffisante. Un versement se **contrepasse** (écriture inverse), il ne se supprime pas.
- **Clôture d'une tontine** : refusée tant qu'un tour validé attend son versement ; les tours planifiés ou à valider sont annulés.
- Il faut au moins une personne ayant `PAYOUT_VALIDATE` (présidente) en plus de l'administrateur pour valider un tour : voir « Utilisateurs ».

## Utilisateurs

- Écran **Administration → Utilisateurs** (administrateur uniquement) : créer un accès pour l'**équipe** (présidente, trésorière, secrétaire, collecteur) ou pour un **membre** relié à sa fiche. Pas d'administrateur supplémentaire ni de rôle plateforme. Une fiche = un seul compte ; le rôle d'un compte membre est figé.
- **Deux modes de remise** :
  - *Par e-mail* (si SMTP configuré, voir ci-dessous) : la personne reçoit un **lien à usage unique** (72 h) pour choisir son mot de passe. Aucun mot de passe ne circule. Renvoi possible depuis la liste (une fois par minute).
  - *Mot de passe provisoire* (sans SMTP, ou en décochant l'envoi) : affiché **une seule fois** (haché en base, jamais dans l'audit), à remettre en main propre. Le jeton de connexion est alors **limité au changement de mot de passe** (le serveur refuse tout le reste) jusqu'à ce qu'il soit remplacé.
- **Mot de passe oublié** : sur l'écran de connexion si SMTP configuré, sinon un message renvoie vers l'administrateur (qui peut réinitialiser). Le lien dure 1 h, ne sert qu'une fois, la réponse est identique que le compte existe ou non. Les liens sont stockés **hachés** (SHA-256) dans une table fermée au rôle applicatif ; tout passe par des fonctions SQL `SECURITY DEFINER`.
- **Révocation immédiate des sessions** : chaque jeton porte la version du compte, vérifiée à **chaque requête** (une lecture par clé primaire). Désactivation, changement de rôle, réinitialisation, changement de mot de passe et « Déconnecter partout » coupent les sessions ouvertes tout de suite. Réactiver un compte ne ressuscite pas un ancien jeton. Un compte d'une association suspendue est refusé aussi.
- **Renouvellement de session** : un jeton opaque valable 30 jours (réglable avec `JWT_REFRESH_TTL_DAYS`, de 1 à 90) est placé dans un cookie `HttpOnly`, `SameSite=Strict`, jamais dans le stockage JavaScript. Il est à usage unique et renouvelé à chaque rotation ; sa réutilisation révoque toute sa famille et invalide les jetons d'accès du compte. La déconnexion révoque la famille de cet appareil. En production HTTPS, définissez `SECURE_COOKIES=true`.
- **Mon espace** : un compte membre ne voit que ses propres cotisations (lues depuis la fiche reliée à son compte, jamais depuis un identifiant envoyé) ; tout le reste de l'API lui répond 403.
- L'administrateur ne peut pas modifier son propre compte ni un autre administrateur (pas de verrouillage possible). L'e-mail est unique sur toute la plateforme.
- Migrations `V7` (mot de passe provisoire) et `V8` (versions de jeton, liens, fonctions SQL, un compte par fiche).

### Limitation des tentatives (par adresse IP)

| Route | Limite (par défaut) | Variable |
|---|---|---|
| Échecs de connexion, par IP | 30 / 15 min | `RATE_LOGIN_IP_MAX` |
| Échecs de connexion, par IP + e-mail | 5 / 15 min (remis à zéro par une connexion réussie) | `RATE_LOGIN_ACCOUNT_MAX` |
| « Mot de passe oublié », par IP | 5 / heure | `RATE_FORGOT_MAX` |
| Lien de réinitialisation, par IP | 20 / heure | `RATE_RESET_MAX` |
| Inscription, par IP | 10 / heure | `RATE_REGISTER_MAX` |
| Codes 2FA faux, par compte (et par IP) | 5 / 15 min | `RATE_2FA_MAX` |

Au-delà : réponse **429** avec l'en-tête `Retry-After`. Le compteur par couple IP + e-mail empêche de verrouiller le compte d'autrui depuis une autre adresse.
**Compteurs partagés :** ils sont stockés dans PostgreSQL (table `rate_event`, fermée au rôle applicatif, fonctions `rate_*`) : toutes les instances du backend voient les mêmes chiffres, un redémarrage ne remet rien à zéro, et l'heure est celle de la base. Chaque compteur utilise sa propre connexion, hors de la transaction de la requête (un échec reste compté même si la requête est annulée). Les lignes périmées sont purgées automatiquement. `RATE_LIMIT_STORE=memory` revient à un compteur en mémoire (une seule instance).
**Points à connaître :** (1) si la base de limitation est momentanément inaccessible, les requêtes passent (avec un avertissement dans les journaux) plutôt que de bloquer tout le monde ; (2) l'adresse IP vient de `X-Forwarded-For` **uniquement si `TRUST_PROXY=true`** (activé dans `docker-compose.yml`, où nginx écrase l'en-tête). N'activez `TRUST_PROXY` que si le backend n'est joignable que par votre proxy, sinon un client pourrait falsifier son IP ; (3) derrière un autre proxy ou un CDN, adaptez la configuration pour que l'adresse reçue soit celle du client.

**Comptes bloqués (administrateur) :** la page Utilisateurs affiche, quand il y en a, la carte « Comptes temporairement bloqués » : compte, motif (mot de passe faux depuis telle IP, ou code 2FA faux), nombre de tentatives, délai restant, et un bouton « Lever le blocage » (tracé dans le journal d'audit). Chaque association ne voit que ses propres comptes. Les blocages visant une adresse IP seule (sans compte) n'y figurent pas : ils sont réservés au propriétaire de la plateforme.

**Propriétaire de la plateforme :** son menu se réduit à **Sécurité**, qui liste TOUS les blocages en cours (comptes, mais aussi adresses IP seules : échecs de connexion en rafale, « mot de passe oublié » ou inscriptions répétés…), avec leur levée. Les levées sont tracées dans les **journaux applicatifs** (le journal d'audit est propre à chaque association).

**Alerte e-mail :** quand les tentatives sur un compte existant viennent d'être bloquées (mot de passe ou code 2FA faux), la personne reçoit un e-mail : date, adresse IP, durée de la suspension, conduite à tenir (changer son mot de passe, activer la 2FA, prévenir l'administrateur). Il n'y a ni lien ni mot de passe dans ce message. Garanties : envoyé au seul titulaire réel (jamais à une adresse tapée au hasard), en arrière-plan (la réponse et son délai ne révèlent pas l'existence du compte), **une alerte par compte et par heure** au plus, et seulement si SMTP est configuré (`MAIL_ENABLED=true`). Limite connue : l'alerte ne dit pas qui attaque, et un tiers peut volontairement bloquer un compte (une fois par heure) pour provoquer l'e-mail ; l'e-mail est alors la seule nuisance.

### Double authentification (2FA)

Chaque utilisateur peut l'activer dans **Mon compte et sécurité** : scan d'un QR code avec une application (Google Authenticator, Microsoft Authenticator, FreeOTP, Aegis…), confirmation par un premier code, puis **8 codes de secours** affichés une seule fois. À la connexion, le mot de passe ne donne qu'un « défi » valable 5 minutes (aucun accès) ; l'accès s'ouvre avec le code à 6 chiffres ou un code de secours.
- Norme TOTP (RFC 6238), tolérance d'un pas de 30 s, **un code ne sert qu'une fois** (anti-rejeu).
- Le secret est **chiffré** en base (AES-256-GCM, clé `TOTP_ENCRYPTION_KEY`, à défaut dérivée de `JWT_SECRET`) ; **changer cette clé rend les secrets existants illisibles**. Les codes de secours ne sont conservés que sous forme d'empreintes.
- Activer ou désactiver la 2FA déconnecte les autres appareils. Désactiver exige le mot de passe et un code.
- Téléphone et codes perdus : l'administrateur utilise **« Retirer la double authentification »** dans Utilisateurs (la personne est déconnectée partout et peut la reconfigurer).
- La 2FA est obligatoire pour le propriétaire de la plateforme, les administratrices d'association et les trésorières. Tant qu'elle n'est pas activée, l'API limite ces comptes à la configuration de sécurité ; elle ne peut pas être désactivée pour ces rôles.

### Mes cotisations
Le compte « membre » voit trois onglets : **Échéances**, **Mes paiements** (date, moyen, montant, numéro de reçu, statut ; les paiements contrepassés restent visibles, barrés) et **Mes tours** (« Prévu » ou « Reçu le … »). Il ne voit ni l'auteur de la saisie ni aucune donnée d'un autre membre.

### Configurer l'envoi d'e-mails (facultatif)

Sans configuration, l'application fonctionne : elle propose le mot de passe provisoire. Pour activer les liens par e-mail, ajoutez dans `.env` (et transmettez-les au service `backend` dans `docker-compose.yml`) :

```
MAIL_ENABLED=true
MAIL_HOST=smtp.exemple.sn
MAIL_PORT=587
MAIL_USERNAME=...
MAIL_PASSWORD=...
MAIL_FROM=no-reply@exemple.sn
APP_PUBLIC_URL=https://app.exemple.sn   # adresse que les destinataires ouvriront
```

`INVITATION_TTL_HOURS` (72) et `RESET_TTL_MINUTES` (60) règlent la durée des liens.

## Avances (trop-perçu)

Quand un membre paie **plus que le reste dû** d'une échéance, le surplus n'est pas refusé : il est **reporté sur les échéances suivantes du même membre**, dans l'ordre des cycles (ex. 25 000 FCFA sur le cycle 1 d'une cotisation de 10 000 : cycle 1 soldé, cycle 2 soldé, cycle 3 payé à 5 000).
- Un paiement reste **un seul encaissement** : un reçu, une seule écriture au grand livre du montant total (libellé « Cotisation cycle 1 (+ avance sur cycles 2, 3) »). La répartition est enregistrée dans `payment_allocation` (append-only).
- **Contrepassation** : tout est défait à l'identique sur toutes les échéances touchées (anciens paiements, sans répartition : une seule échéance, comme avant).
- Au-delà du total des échéances déjà générées, le surplus reste en **crédit membre**. Le crédit est visible dans « Mes cotisations » et s'applique automatiquement aux prochaines échéances créées pour ce membre dans cette tontine ; les crédits les plus anciens sont utilisés en premier.
- Mobile money : la répartition est calculée à la **confirmation** de l'opérateur (état des échéances à ce moment-là) ; si l'échéance visée a été soldée entre-temps, le paiement s'applique aux suivantes.
- Les échéances payées d'avance s'affichent normalement dans « Mes cotisations » ; l'onglet « Mes paiements » montre les cycles couverts et un badge « avance ».

## Pénalités de retard

Si une tontine a une règle de pénalité, le backend la calcule **chaque nuit à 02h00 (Africa/Dakar)** pour toutes les échéances en retard (`PENALTIES_CRON` pour changer l'horaire). Le bouton « Recalculer » de la page *Pénalités* lance le même calcul tout de suite ; il est sans danger si on le répète.
- **Proposée** : le calcul crée ou met à jour la proposition (une par échéance) tant que personne ne l'a traitée.
- **Appliquée** : un président ou l'administrateur la **valide** en confirmant le montant affiché (si le montant a changé entre-temps, la validation est refusée). Elle est alors **figée** et visible par le membre dans « Mes cotisations ».
- **Exonération** : le trésorier, le président ou l'administrateur la demande avec un **motif obligatoire** (5 caractères minimum) ; un président ou l'administrateur **autre que le demandeur** l'approuve (exonérée, définitif) ou la refuse (retour à « proposée »). La règle « deux personnes différentes » est aussi imposée par la base de données.
- Il faut donc **au moins deux personnes** parmi administrateur et présidents pour traiter une exonération.
- Journal d'audit : calcul, validation, demande, approbation, refus (sans donnée sensible).
- **Encaissement** : les paiements partiels en espèces sont confirmés immédiatement ; les paiements mobiles restent en attente jusqu'au rapprochement de la référence opérateur. Chaque encaissement confirmé reçoit un numéro de reçu et une écriture au grand livre. Une contrepassation ajoute une écriture inverse et exige un motif.
- **Limites actuelles** : le calcul est à la journée près ; une proposition sur une échéance annulée ou soldée reste visible.

## Règles à ne jamais enfreindre

1. L'application se connecte avec le rôle `mbotaay_V1` (variable `DB_APP_USER`), **jamais** avec le propriétaire (sinon la RLS est contournée).
2. On ne modifie ni ne supprime jamais une écriture de `ledger_entry` : on **contrepasse**.
3. Un paiement mobile saisi à la main n'est pas confirmé tant qu'un opérateur ne l'a pas confirmé.
4. Tout nouveau tableau contenant des données d'association doit avoir `organization_id` **et** sa politique RLS.

## Sauvegardes

```bash
./scripts/backup.sh            # produit backups/mbotaay-AAAAMMJJ-HHMMSS.dump
./scripts/restore.sh backups/mbotaay-....dump
```
Externalisez ensuite le dossier `backups/` (stockage objet chiffré) et **testez la restauration régulièrement**.

## Changer le nom ou le mot de passe du rôle applicatif d'une base DÉJÀ créée

Le script `db/init/01-create-app-role.sh` ne s'exécute qu'à la **première** création du volume PostgreSQL. Sur une base existante, modifiez `.env` (`DB_APP_USER`, `DB_APP_PASSWORD`) **et** appliquez dans la base (en tant que propriétaire) :

```sql
ALTER ROLE mbotaay_app RENAME TO "mbotaay_V1";               -- le nom exact, majuscules comprises (guillemets obligatoires)
ALTER ROLE "mbotaay_V1" PASSWORD 'P@ssw0rd2026';
ALTER DATABASE mbotaay SET app.db_role = 'mbotaay_V1';        -- pour que les futures migrations accordent les droits à ce rôle
```

(`ALTER ROLE … RENAME` efface le mot de passe : d'où la 2e ligne.) Seule solution alternative : `docker compose down -v`, qui **supprime toutes les données**.

## Dépannage

- **`ports are not available` / `bind: ... forbidden by its access permissions`** (fréquent sous Windows) : le port est déjà utilisé ou réservé. Changez `DB_HOST_PORT` ou `WEB_PORT` dans `.env`, puis relancez `docker compose up --build`. Pour voir les plages réservées par Windows : `netsh interface ipv4 show excludedportrange protocol=tcp`.
- Après un renommage ou un changement de mots de passe de base, repartez d'un volume propre : `docker compose down -v`.
#   m b o t a a y  
 