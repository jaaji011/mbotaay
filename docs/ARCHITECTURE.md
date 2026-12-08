# Architecture — Mbotaay, plateforme SaaS de gestion de tontines

> Document de référence de la **Phase 1–4** (analyse, modules, modélisation, architecture backend).
> Il fusionne `PROMPT.txt` (logiciel de gestion) et `PROMPT MAITRE.txt` (SaaS multi-organisations). En cas de divergence, **PROMPT MAITRE prévaut** (produit SaaS multi-tenant, public cible : associations et groupements de femmes au Sénégal).

## 1. Décisions structurantes

| # | Décision | Justification |
|---|----------|---------------|
| D1 | **Monolithe modulaire** Spring Boot (pas de microservices) | Équipe réduite, cohérence transactionnelle indispensable pour la finance, déploiement simple sur un VPS. Les modules sont des packages découplés, extractibles plus tard. |
| D2 | **Multi-tenant : une base, un schéma, colonne `organization_id` + PostgreSQL Row Level Security** | Moins coûteux à exploiter que « une base par client » pour des milliers de petites associations. L'isolation est garantie **deux fois** : filtrage applicatif ET RLS en base. |
| D3 | **Le tenant vient du JWT, jamais du client** (pas de header `X-Tenant` modifiable) | Un utilisateur ne peut pas désigner une autre organisation. |
| D4 | **Grand livre immuable (`ledger_entry`) en écriture seule** | Exigence métier : pas de suppression d'une transaction validée ; corrections par **contrepassation**. Appliqué par droits SQL + triggers. |
| D5 | **Montants en `BIGINT` FCFA** (XOF n'a pas de centimes) | Aucune erreur d'arrondi flottant. |
| D6 | **Un paiement mobile n'est jamais confirmé sur déclaration** | Contrainte SQL : un paiement non-espèces saisi manuellement reste `PENDING_VERIFICATION` jusqu'à confirmation par webhook opérateur ou rapprochement. |
| D7 | **Fonds cloisonnés par tontine** | Chaque écriture du grand livre porte `tontine_id` (ou `fund_scope = ORGANIZATION` pour les frais généraux). Les soldes se calculent par fonds. |
| D8 | **Flyway** pour le schéma, **deux rôles PostgreSQL** (propriétaire pour migrer, `mbotaay_V1` (variable `DB_APP_USER`) pour l'application) | La RLS ne s'applique pas au propriétaire des tables : l'application ne doit jamais se connecter avec ce rôle. |

## 2. Vue d'ensemble

```mermaid
flowchart LR
  U[Navigateur / mobile] -->|HTTPS| N[Nginx + SSL]
  N -->|/| F[Frontend React statique]
  N -->|/api| B[Backend Spring Boot]
  B --> P[(PostgreSQL 16 + RLS)]
  B -.Wave Checkout SaaS optionnel.-> O[Wave / Orange Money / Free Money]
  B -.futur.-> S[SMS / WhatsApp]
  P --> K[Sauvegardes pg_dump chiffrées, externalisées]
```

### Modules backend (packages `sn.mbotaay.*`)

| Package | Responsabilité |
|---------|----------------|
| `tenant` | `TenantContext`, gestionnaire de transactions qui injecte le tenant dans PostgreSQL |
| `security` | JWT, rôles, permissions, filtre d'authentification |
| `domain` | Entités JPA et énumérations |
| `repo` | Repositories Spring Data |
| `service` | Règles métier : paiements, contrepassation, pénalités, échéances, audit |
| `web` | Contrôleurs REST, DTO, gestion d'erreurs |

## 3. Isolation multi-tenant (le point le plus critique)

```mermaid
sequenceDiagram
  participant C as Client
  participant F as JwtAuthenticationFilter
  participant T as TenantTransactionManager
  participant DB as PostgreSQL
  C->>F: Requête + JWT (claim org)
  F->>F: Valide la signature, remplit TenantContext
  F->>T: Appel service @Transactional
  T->>DB: BEGIN; set_config('app.current_tenant', orgId, true)
  DB-->>T: Les politiques RLS filtrent toutes les lignes
  T->>DB: COMMIT (le paramètre local disparaît)
```

- `set_config(..., true)` est **local à la transaction** : aucune fuite entre requêtes avec le pool de connexions.
- Si aucun tenant n'est défini, `app_current_tenant()` renvoie `NULL` et **aucune ligne n'est visible** (échec sûr).
- Le super-administrateur plateforme n'a accès qu'aux tables `organization`, `subscription`, `subscription_plan`. Il **ne lit pas** les données financières des associations.
- La connexion (login) se fait avant de connaître le tenant : elle passe par une fonction `SECURITY DEFINER` limitée (`auth_find_user`).

## 4. Modèle de données (conceptuel)

```mermaid
erDiagram
  ORGANIZATION ||--o{ APP_USER : emploie
  ORGANIZATION ||--o{ MEMBER : compte
  ORGANIZATION ||--o{ TONTINE : gere
  ORGANIZATION ||--o{ SUBSCRIPTION : souscrit
  SUBSCRIPTION_PLAN ||--o{ SUBSCRIPTION : definit
  TONTINE ||--o{ TONTINE_PARTICIPANT : inclut
  MEMBER ||--o{ TONTINE_PARTICIPANT : participe
  TONTINE ||--o{ INSTALLMENT : echeances
  MEMBER ||--o{ INSTALLMENT : doit
  INSTALLMENT ||--o{ PAYMENT : regle
  PAYMENT ||--o{ LEDGER_ENTRY : ecrit
  TONTINE ||--o{ LEDGER_ENTRY : fonds
  TONTINE ||--o{ PAYOUT : distribue
  MEMBER ||--o{ PAYOUT : beneficie
  LEDGER_ENTRY ||--o| LEDGER_ENTRY : contrepasse
  ORGANIZATION ||--o{ AUDIT_LOG : journalise
```

Tables : voir `backend/src/main/resources/db/migration/`.

## 5. Cycle de vie d'un paiement

```mermaid
stateDiagram-v2
  [*] --> CONFIRMED: Espèces saisies par la trésorière
  [*] --> PENDING_VERIFICATION: Mobile money saisi manuellement
  PENDING_VERIFICATION --> CONFIRMED: Webhook opérateur / rapprochement
  PENDING_VERIFICATION --> FAILED: Rejeté
  CONFIRMED --> REVERSED: Contrepassation (écriture inverse, jamais de suppression)
```

À la confirmation : l'échéance est mise à jour, une écriture `IN` est ajoutée au grand livre, un numéro de reçu est attribué, l'action est auditée — **dans une seule transaction**.

## 6. Rôles et permissions

Rôles : `PLATFORM_ADMIN`, `ORG_ADMIN`, `PRESIDENT`, `TREASURER`, `SECRETARY`, `COLLECTOR`, `MEMBER`.
Chaque rôle reçoit un ensemble de permissions par défaut (`Permission`), vérifiées par `@PreAuthorize("hasAuthority('...')")`.
Les permissions personnalisables par organisation sont stockées en base et appliquées par le filtre d'authentification (voir ROADMAP).

## 7. Sécurité (état de la base)

| Exigence | État |
|----------|------|
| Mots de passe hachés BCrypt | ✅ |
| JWT signé HS256, secret via variable d'environnement | ✅ |
| Contrôle d'accès par permission | ✅ |
| RLS PostgreSQL + rôle applicatif non propriétaire | ✅ |
| Grand livre et audit append-only (droits + triggers) | ✅ |
| Validation des entrées (Bean Validation) | ✅ |
| Injection SQL : requêtes paramétrées uniquement | ✅ |
| CSRF : jeton d'accès Bearer ; cookie de renouvellement `HttpOnly`, `SameSite=Strict`, limité au chemin `/api/v1/auth` | ✅ |
| XSS : API JSON, échappement natif de React, CSP via Nginx | ✅ (base) |
| HTTPS | ⚙️ à activer au déploiement (certbot / Caddy) |
| Refresh token à usage unique en cookie, verrouillage durable après échecs, 2FA obligatoire pour les rôles sensibles | ✅ |
| Sauvegardes | ✅ scripts `scripts/backup.sh` et `restore.sh` ; externalisation à configurer |

## 8. Points à valider avec vous (hypothèses prises)

1. **Prêts et financements extérieurs** (PROMPT.txt) : le grand livre prévoit `LOAN` et `REFUND`, mais les écrans et règles sont en Phase 2.
2. **Langues** : français par défaut ; le wolof nécessite un fichier de traduction (à fournir/valider avec des locuteurs).
3. **Prix des abonnements** : valeurs de départ dans `V4__seed_plans.sql`, modifiables depuis l'administration plateforme.
4. **Paiements externes** : Wave Checkout pour les abonnements SaaS est implémenté mais désactivé tant que le compte marchand, les secrets et l'URL HTTPS ne sont pas configurés. L'encaissement des cotisations par Wave / Orange Money / Free Money nécessite des intégrations marchandes distinctes ; pour les paiements mobiles saisis manuellement, le rapprochement par référence reste disponible.
5. **Conformité** : la collecte de données personnelles au Sénégal relève de la CDP (loi 2008-12). Prévoir mentions légales et consentement avant mise en production.
