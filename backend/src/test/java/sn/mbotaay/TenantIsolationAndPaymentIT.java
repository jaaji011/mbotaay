package sn.mbotaay;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Test d'intégration de bout en bout sur un vrai PostgreSQL (Testcontainers, Docker requis).
 * Vérifie : isolation entre associations, règle « mobile non confirmé sur déclaration »,
 * grand livre par contrepassation, contrôle d'accès par rôle.
 */
@Testcontainers
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TenantIsolationAndPaymentIT {

    @Container
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine")
            .withInitScript("test-init.sql");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", pg::getJdbcUrl);
        r.add("spring.datasource.username", () -> "mbotaay_app");
        r.add("spring.datasource.password", () -> "app-test-password");
        r.add("spring.flyway.url", pg::getJdbcUrl);
        r.add("spring.flyway.user", pg::getUsername);
        r.add("spring.flyway.password", pg::getPassword);
        r.add("app.jwt.secret", () -> "integration-test-secret-integration-test-secret");
        r.add("app.rate-limit.register-max", () -> "1000");   // les tests créent beaucoup d'associations depuis la même IP
        r.add("app.rate-limit.forgot-max", () -> "6");
        r.add("app.platform-admin.email", () -> "plateforme@test.sn");
        r.add("app.platform-admin.password", () -> "PlateformeTest#2026");
        r.add("app.rate-limit.login-ip-max", () -> "1000");   // seule la limite par compte est testée ici
    }

    @Autowired
    TestRestTemplate http;

    @SuppressWarnings("unchecked")
    private Map<String, Object> call(HttpMethod method, String path, String token, Object body, HttpStatus expected) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            h.setBearerAuth(token);
        }
        ResponseEntity<Map> res = http.exchange(path, method, new HttpEntity<>(body, h), Map.class);
        assertThat(res.getStatusCode()).as(method + " " + path + " -> " + res.getBody()).isEqualTo(expected);
        return res.getBody();
    }

    private String register(String org, String email) {
        Map<String, Object> r = call(HttpMethod.POST, "/api/v1/auth/register", null, Map.of(
                "organizationName", org, "adminFullName", "Admin " + org,
                "email", email, "password", "MotDePasse#2026"), HttpStatus.CREATED);
        return (String) r.get("token");
    }

    @Test
    @SuppressWarnings("unchecked")
    void fullFlow_isolation_ledger_andMobileRule() {
        String tokenA = register("Association A", "a@test.sn");
        String tokenB = register("Association B", "b@test.sn");

        // --- Association A : membre, tontine, participant, échéances
        Map<String, Object> member = call(HttpMethod.POST, "/api/v1/members", tokenA, Map.of(
                "firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.CREATED);
        Map<String, Object> tontine = call(HttpMethod.POST, "/api/v1/tontines", tokenA, Map.of(
                "name", "Tontine mensuelle", "type", "MONTHLY", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().toString()), HttpStatus.CREATED);
        String tontineId = (String) tontine.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/participants", tokenA,
                Map.of("memberId", member.get("id")), HttpStatus.CREATED);
        ResponseEntity<List> gen = http.exchange("/api/v1/tontines/" + tontineId + "/installments/generate",
                HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 1), authJson(tokenA)), List.class);
        assertThat(gen.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String installmentId = (String) ((Map<String, Object>) gen.getBody().get(0)).get("id");

        // --- Espèces : confirmé tout de suite, solde = 4 000
        Map<String, Object> cash = call(HttpMethod.POST, "/api/v1/payments", tokenA, Map.of(
                "installmentId", installmentId, "amountXof", 4000, "method", "CASH"), HttpStatus.CREATED);
        assertThat(cash.get("status")).isEqualTo("CONFIRMED");
        assertThat(cash.get("receiptNumber")).isNotNull();
        assertThat(balance(tokenA, tontineId)).isEqualTo(4000);

        // --- Mobile money : référence obligatoire, puis reste en attente (aucun effet sur le solde)
        call(HttpMethod.POST, "/api/v1/payments", tokenA, Map.of(
                "installmentId", installmentId, "amountXof", 2000, "method", "WAVE"), HttpStatus.UNPROCESSABLE_ENTITY);
        Map<String, Object> wave = call(HttpMethod.POST, "/api/v1/payments", tokenA, Map.of(
                "installmentId", installmentId, "amountXof", 2000, "method", "WAVE", "providerRef", "TX-123"),
                HttpStatus.CREATED);
        assertThat(wave.get("status")).isEqualTo("PENDING_VERIFICATION");
        assertThat(balance(tokenA, tontineId)).isEqualTo(4000);

        // --- Rapprochement avec une mauvaise référence : refusé ; avec la bonne : confirmé
        String waveId = (String) wave.get("id");
        call(HttpMethod.POST, "/api/v1/payments/" + waveId + "/reconcile", tokenA,
                Map.of("providerRef", "TX-999"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/payments/" + waveId + "/reconcile", tokenA,
                Map.of("providerRef", "TX-123"), HttpStatus.OK);
        assertThat(balance(tokenA, tontineId)).isEqualTo(6000);

        // --- Contrepassation du paiement en espèces : solde 2 000, l'historique est conservé
        call(HttpMethod.POST, "/api/v1/payments/" + cash.get("id") + "/reverse", tokenA,
                Map.of("reason", "Erreur de saisie"), HttpStatus.OK);
        assertThat(balance(tokenA, tontineId)).isEqualTo(2000);
        // une seconde contrepassation est refusée
        call(HttpMethod.POST, "/api/v1/payments/" + cash.get("id") + "/reverse", tokenA,
                Map.of("reason", "Encore"), HttpStatus.UNPROCESSABLE_ENTITY);

        // --- Association B ne voit RIEN de A
        Map<String, Object> bMembers = call(HttpMethod.GET, "/api/v1/members", tokenB, null, HttpStatus.OK);
        assertThat((List<?>) bMembers.get("content")).isEmpty();
        call(HttpMethod.GET, "/api/v1/tontines/" + tontineId + "/balance", tokenB, null, HttpStatus.NOT_FOUND);
        call(HttpMethod.POST, "/api/v1/payments", tokenB, Map.of(
                "installmentId", installmentId, "amountXof", 1000, "method", "CASH"), HttpStatus.NOT_FOUND);

        // --- Sans jeton : 401
        call(HttpMethod.GET, "/api/v1/members", null, null, HttpStatus.UNAUTHORIZED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void members_crud_filters_statuses_andImport() {
        String token = register("Association Membres", "membres@test.sn");
        String other = register("Association Autre", "autre@test.sn");

        // Création + doublon de téléphone (même numéro écrit autrement) => 409
        Map<String, Object> awa = call(HttpMethod.POST, "/api/v1/members", token, Map.of(
                "firstName", "Awa", "lastName", "Diop", "phone", "77 123 45 67", "sex", "F", "category", "Fondatrice"),
                HttpStatus.CREATED);
        assertThat(awa.get("phone")).isEqualTo("771234567");
        assertThat(awa.get("memberNumber")).isEqualTo("M0001");
        call(HttpMethod.POST, "/api/v1/members", token, Map.of(
                "firstName", "Doublon", "lastName", "Test", "phone", "+221771234567"), HttpStatus.CONFLICT);

        // Import : un aperçu (dryRun) n'enregistre rien ; le vrai import crée les lignes valides et rapporte les autres
        List<Map<String, Object>> rows = List.of(
                Map.of("line", 2, "firstName", "Fatou", "lastName", "Ba", "phone", "78 111 22 33", "sex", "femme", "joinedOn", "15/03/2025"),
                Map.of("line", 3, "firstName", "Moussa", "lastName", "Fall", "phone", "771234567"),
                Map.of("line", 4, "firstName", "Ndeye", "lastName", "Sow", "phone", "abc"),
                Map.of("line", 5, "firstName", "Bineta", "lastName", "Gueye", "phone", "70 555 44 33", "category", "Cotisante"));
        Map<String, Object> dry = call(HttpMethod.POST, "/api/v1/members/import", token,
                Map.of("rows", rows, "dryRun", true), HttpStatus.OK);
        assertThat(dry.get("valid")).isEqualTo(2);
        assertThat(dry.get("created")).isEqualTo(0);
        assertThat((List<?>) call(HttpMethod.GET, "/api/v1/members", token, null, HttpStatus.OK).get("content")).hasSize(1);
        Map<String, Object> done = call(HttpMethod.POST, "/api/v1/members/import", token,
                Map.of("rows", rows, "dryRun", false), HttpStatus.OK);
        assertThat(done.get("created")).isEqualTo(2);
        assertThat((List<?>) done.get("errors")).hasSize(2);

        // Filtres et pagination
        Map<String, Object> page1 = call(HttpMethod.GET, "/api/v1/members?size=2&page=0&sort=lastName", token, null, HttpStatus.OK);
        assertThat(((Number) page1.get("totalElements")).intValue()).isEqualTo(3);
        assertThat((List<?>) page1.get("content")).hasSize(2);
        assertThat((List<?>) call(HttpMethod.GET, "/api/v1/members?q=fatou", token, null, HttpStatus.OK).get("content")).hasSize(1);
        assertThat((List<?>) call(HttpMethod.GET, "/api/v1/members?category=cotisante", token, null, HttpStatus.OK).get("content")).hasSize(1);

        // Statuts : motif obligatoire, archivage masqué par défaut, restauration
        String awaId = (String) awa.get("id");
        call(HttpMethod.POST, "/api/v1/members/" + awaId + "/status", token, Map.of("status", "SUSPENDED"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/members/" + awaId + "/status", token,
                Map.of("status", "ARCHIVED"), HttpStatus.OK);
        assertThat((List<?>) call(HttpMethod.GET, "/api/v1/members", token, null, HttpStatus.OK).get("content")).hasSize(2);
        assertThat((List<?>) call(HttpMethod.GET, "/api/v1/members?status=ARCHIVED", token, null, HttpStatus.OK).get("content")).hasSize(1);
        call(HttpMethod.PUT, "/api/v1/members/" + awaId, token, Map.of(
                "firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.UNPROCESSABLE_ENTITY);   // archivé : non modifiable
        call(HttpMethod.POST, "/api/v1/members/" + awaId + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.OK);

        // Un membre d'une autre association est introuvable
        call(HttpMethod.GET, "/api/v1/members/" + awaId, other, null, HttpStatus.NOT_FOUND);
    }

    @Test
    @SuppressWarnings("unchecked")
    void tontines_lifecycle_editRules_andDeletion() {
        String token = register("Association Tontines", "tontines@test.sn");
        String other = register("Association Voisine", "voisine@test.sn");
        Map<String, Object> body = Map.of("name", "Brouillon", "type", "MONTHLY", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().toString());

        // Un brouillon vide se supprime vraiment ; ensuite il est introuvable
        Map<String, Object> draft = call(HttpMethod.POST, "/api/v1/tontines", token, body, HttpStatus.CREATED);
        assertThat(draft.get("deletable")).isEqualTo(true);
        call(HttpMethod.DELETE, "/api/v1/tontines/" + draft.get("id"), other, null, HttpStatus.NOT_FOUND);   // pas celle d'une autre association
        call(HttpMethod.DELETE, "/api/v1/tontines/" + draft.get("id"), token, null, HttpStatus.NO_CONTENT);
        call(HttpMethod.GET, "/api/v1/tontines/" + draft.get("id"), token, null, HttpStatus.NOT_FOUND);

        // Activer sans participant : refusé. Avec un participant : accepté.
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", token, body, HttpStatus.CREATED);
        String id = (String) t.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.UNPROCESSABLE_ENTITY);
        Map<String, Object> member = call(HttpMethod.POST, "/api/v1/members", token, Map.of(
                "firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/participants", token, Map.of("memberId", member.get("id")), HttpStatus.CREATED);
        Map<String, Object> active = call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.OK);
        assertThat(active.get("status")).isEqualTo("ACTIVE");
        // Pas de retour au brouillon, pas de suppression d'une tontine active
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "DRAFT"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.DELETE, "/api/v1/tontines/" + id, token, null, HttpStatus.UNPROCESSABLE_ENTITY);

        // Échéances générées : montant verrouillé, nom modifiable
        ResponseEntity<List> gen = http.exchange("/api/v1/tontines/" + id + "/installments/generate",
                HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 2), authJson(token)), List.class);
        assertThat(gen.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String firstInstallment = (String) ((Map<String, Object>) gen.getBody().get(0)).get("id");
        call(HttpMethod.PUT, "/api/v1/tontines/" + id, token, Map.of("name", "Brouillon", "type", "MONTHLY",
                "frequency", "MONTHLY", "contributionAmountXof", 20000, "startDate", LocalDate.now().toString()),
                HttpStatus.UNPROCESSABLE_ENTITY);
        Map<String, Object> renamed = call(HttpMethod.PUT, "/api/v1/tontines/" + id, token, Map.of("name", "Tontine des fondatrices",
                "type", "MONTHLY", "frequency", "MONTHLY", "contributionAmountXof", 10000,
                "startDate", LocalDate.now().toString()), HttpStatus.OK);
        assertThat(renamed.get("name")).isEqualTo("Tontine des fondatrices");
        assertThat(renamed.get("structureLocked")).isEqualTo(true);

        // Suspendue : motif obligatoire, et plus aucun paiement possible ; réactivée : les paiements reprennent
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "SUSPENDED"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token,
                Map.of("status", "SUSPENDED", "reason", "Assemblée en attente"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/payments", token, Map.of(
                "installmentId", firstInstallment, "amountXof", 1000, "method", "CASH"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.OK);
        Map<String, Object> pay = call(HttpMethod.POST, "/api/v1/payments", token, Map.of(
                "installmentId", firstInstallment, "amountXof", 1000, "method", "CASH"), HttpStatus.CREATED);
        assertThat(pay.get("status")).isEqualTo("CONFIRMED");

        // Clôture : refusée tant qu'une échéance est partiellement payée, acceptée une fois la cotisation contrepassée
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token,
                Map.of("status", "CLOSED", "reason", "Fin du cycle"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/payments/" + pay.get("id") + "/reverse", token, Map.of("reason", "Erreur de saisie"), HttpStatus.OK);
        Map<String, Object> closed = call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token,
                Map.of("status", "CLOSED", "reason", "Fin du cycle"), HttpStatus.OK);
        assertThat(closed.get("status")).isEqualTo("CLOSED");
        assertThat((List<?>) closed.get("nextStatuses")).isEmpty();

        // Clôturée : lecture seule, statut définitif, historique conservé (échéances annulées, pas supprimées)
        call(HttpMethod.PUT, "/api/v1/tontines/" + id, token, Map.of("name", "Autre nom", "type", "MONTHLY",
                "frequency", "MONTHLY", "contributionAmountXof", 10000, "startDate", LocalDate.now().toString()),
                HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.DELETE, "/api/v1/tontines/" + id, token, null, HttpStatus.UNPROCESSABLE_ENTITY);
        ResponseEntity<List> kept = http.exchange("/api/v1/tontines/" + id + "/installments", HttpMethod.GET,
                new HttpEntity<>(null, authJson(token)), List.class);
        assertThat(kept.getBody()).hasSize(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void payouts_rotation_fourEyes_andLedger() {
        String token = register("Association Tours", "tours@test.sn");
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", token, Map.of("name", "Tours", "type", "ROTATIVE",
                "frequency", "MONTHLY", "contributionAmountXof", 10000, "startDate", LocalDate.now().toString(),
                "rotationMode", "AUTO"), HttpStatus.CREATED);
        String id = (String) t.get("id");
        Map<String, Object> awa = call(HttpMethod.POST, "/api/v1/members", token, Map.of(
                "firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/participants", token, Map.of("memberId", awa.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.OK);

        // Ordre : le mode automatique refuse l'ordre manuel et inversement ; le tirage numérote les participants
        call(HttpMethod.PUT, "/api/v1/tontines/" + id + "/rotation", token, Map.of("memberIds", List.of(awa.get("id"))), HttpStatus.UNPROCESSABLE_ENTITY);
        Map<String, Object> drawn = call(HttpMethod.POST, "/api/v1/tontines/" + id + "/rotation/draw", token, null, HttpStatus.OK);
        assertThat(((List<Map<String, Object>>) drawn.get("participants")).get(0).get("rotationOrder")).isEqualTo(1);

        // Pas de distribution sans échéance
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/payouts/plan", token, null, HttpStatus.UNPROCESSABLE_ENTITY);
        ResponseEntity<List> gen = http.exchange("/api/v1/tontines/" + id + "/installments/generate",
                HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 2), authJson(token)), List.class);
        String cycle1 = (String) ((Map<String, Object>) gen.getBody().get(0)).get("id");

        ResponseEntity<List> planned = http.exchange("/api/v1/tontines/" + id + "/payouts/plan",
                HttpMethod.POST, new HttpEntity<>(null, authJson(token)), List.class);
        assertThat(planned.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(planned.getBody()).hasSize(2);
        String payout1 = (String) ((Map<String, Object>) planned.getBody().get(0)).get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/payouts/plan", token, null, HttpStatus.UNPROCESSABLE_ENTITY);   // déjà planifié
        call(HttpMethod.PUT, "/api/v1/tontines/" + id + "/rotation", token, Map.of("memberIds", List.of(awa.get("id"))), HttpStatus.UNPROCESSABLE_ENTITY);

        // Soumission refusée tant que le pot n'est pas collecté
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/submit", token, null, HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/payments", token, Map.of("installmentId", cycle1, "amountXof", 10000, "method", "CASH"), HttpStatus.CREATED);
        Map<String, Object> submitted = call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/submit", token, null, HttpStatus.OK);
        assertThat(submitted.get("status")).isEqualTo("PENDING_VALIDATION");
        assertThat(((Number) submitted.get("expectedXof")).longValue()).isEqualTo(10000L);

        // Quatre yeux : le créateur ne peut pas valider, et l'écran ne lui propose pas l'action
        assertThat((List<String>) submitted.get("actions")).doesNotContain("VALIDATE");
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/validate", token, null, HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/pay", token, null, HttpStatus.UNPROCESSABLE_ENTITY);   // pas validée
        assertThat(balance(token, id)).isEqualTo(10000L);   // rien n'est sorti de la caisse

        // Annulation : motif obligatoire ; le cycle peut être replanifié
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/cancel", token, Map.of(), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout1 + "/cancel", token, Map.of("reason", "Erreur de bénéficiaire"), HttpStatus.OK);
        ResponseEntity<List> replanned = http.exchange("/api/v1/tontines/" + id + "/payouts/plan",
                HttpMethod.POST, new HttpEntity<>(null, authJson(token)), List.class);
        assertThat(replanned.getBody()).hasSize(1);

        // Clôture : cycle 1 soldé, cycle 2 à venir -> possible ; les distributions non versées sont annulées avec elle
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", token, Map.of("status", "CLOSED", "reason", "Fin de test"), HttpStatus.OK);
        ResponseEntity<List> after = http.exchange("/api/v1/tontines/" + id + "/payouts",
                HttpMethod.GET, new HttpEntity<>(null, authJson(token)), List.class);
        for (Object o : after.getBody()) {
            assertThat(((Map<String, Object>) o).get("status")).isEqualTo("CANCELLED");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void users_invite_temporaryPassword_andFourEyesPayout() {
        String admin = register("Association Equipe", "equipe@test.sn");
        String other = register("Association Autre", "autre@test.sn");

        // Invitation : rôle attribuable seulement, e-mail unique sur toute la plateforme
        call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Admin 2", "email", "a2@test.sn", "role", "ORG_ADMIN"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Doublon", "email", "autre@test.sn", "role", "TREASURER"), HttpStatus.CONFLICT);
        Map<String, Object> created = call(HttpMethod.POST, "/api/v1/users", admin,
                Map.of("fullName", "Pierre Président", "email", "pierre@test.sn", "role", "PRESIDENT"), HttpStatus.CREATED);
        String temp = (String) created.get("temporaryPassword");
        String presidentId = (String) ((Map<String, Object>) created.get("user")).get("id");
        assertThat(temp).hasSizeGreaterThanOrEqualTo(10);
        assertThat(created.toString()).doesNotContain("passwordHash");

        // Un autre administrateur ne voit ni ne modifie cet utilisateur
        call(HttpMethod.POST, "/api/v1/users/" + presidentId + "/status", other, Map.of("status", "DISABLED"), HttpStatus.NOT_FOUND);
        // Un non-administrateur ne gère pas les utilisateurs
        Map<String, Object> login = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "pierre@test.sn", "password", temp), HttpStatus.OK);
        String limited = (String) login.get("token");
        assertThat(login.get("mustChangePassword")).isEqualTo(true);

        // Jeton « mot de passe provisoire » : rien d'autre que le changement de mot de passe
        call(HttpMethod.GET, "/api/v1/tontines", limited, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.GET, "/api/v1/users", limited, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.POST, "/api/v1/account/password", limited, Map.of("currentPassword", "faux", "newPassword", "NouveauMdp#2027"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/account/password", limited, Map.of("currentPassword", temp, "newPassword", "court"), HttpStatus.BAD_REQUEST);
        Map<String, Object> changed = call(HttpMethod.POST, "/api/v1/account/password", limited,
                Map.of("currentPassword", temp, "newPassword", "NouveauMdp#2027"), HttpStatus.OK);
        String president = (String) changed.get("token");
        assertThat(changed.get("mustChangePassword")).isEqualTo(false);
        call(HttpMethod.GET, "/api/v1/tontines", president, null, HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/users", president, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "pierre@test.sn", "password", temp), HttpStatus.UNAUTHORIZED);   // l'ancien ne marche plus

        // Quatre yeux de bout en bout : l'administrateur crée et soumet, la présidente valide, l'administrateur verse
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", admin, Map.of("name", "Equipe", "type", "ROTATIVE",
                "frequency", "MONTHLY", "contributionAmountXof", 10000, "startDate", LocalDate.now().toString(), "rotationMode", "AUTO"), HttpStatus.CREATED);
        String id = (String) t.get("id");
        Map<String, Object> awa = call(HttpMethod.POST, "/api/v1/members", admin, Map.of("firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/participants", admin, Map.of("memberId", awa.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/status", admin, Map.of("status", "ACTIVE"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/tontines/" + id + "/rotation/draw", admin, null, HttpStatus.OK);
        ResponseEntity<List> gen = http.exchange("/api/v1/tontines/" + id + "/installments/generate",
                HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 1), authJson(admin)), List.class);
        String inst = (String) ((Map<String, Object>) gen.getBody().get(0)).get("id");
        call(HttpMethod.POST, "/api/v1/payments", admin, Map.of("installmentId", inst, "amountXof", 10000, "method", "CASH"), HttpStatus.CREATED);
        ResponseEntity<List> planned = http.exchange("/api/v1/tontines/" + id + "/payouts/plan",
                HttpMethod.POST, new HttpEntity<>(null, authJson(admin)), List.class);
        String payout = (String) ((Map<String, Object>) planned.getBody().get(0)).get("id");
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/submit", admin, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/validate", admin, null, HttpStatus.UNPROCESSABLE_ENTITY);   // créateur
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/validate", president, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/pay", president, null, HttpStatus.FORBIDDEN);   // la présidente ne verse pas
        Map<String, Object> paid = call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/pay", admin, null, HttpStatus.OK);
        assertThat(paid.get("status")).isEqualTo("PAID");
        assertThat(balance(admin, id)).isEqualTo(0L);
        // Contrepassation par la présidente : l'argent revient en caisse
        call(HttpMethod.POST, "/api/v1/tontines/payouts/" + payout + "/reverse", president, Map.of("reason", "Erreur de bénéficiaire"), HttpStatus.OK);
        assertThat(balance(admin, id)).isEqualTo(10000L);

        // Désactivation : plus de connexion ; réactivation puis réinitialisation : nouveau mot de passe provisoire
        call(HttpMethod.POST, "/api/v1/users/" + presidentId + "/status", admin, Map.of("status", "DISABLED"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "pierre@test.sn", "password", "NouveauMdp#2027"), HttpStatus.UNAUTHORIZED);
        call(HttpMethod.POST, "/api/v1/users/" + presidentId + "/status", admin, Map.of("status", "ACTIVE"), HttpStatus.OK);
        Map<String, Object> reset = call(HttpMethod.POST, "/api/v1/users/" + presidentId + "/reset-password", admin, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "pierre@test.sn", "password", reset.get("temporaryPassword")), HttpStatus.OK);

        // L'administrateur ne peut pas toucher à son propre compte
        Map<String, Object> adminLogin = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "equipe@test.sn", "password", "MotDePasse#2026"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/users/" + adminLogin.get("userId") + "/status", admin, Map.of("status", "DISABLED"), HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sessions_revocation_recovery_andMemberAccount() {
        String admin = register("Association Sessions", "sessions@test.sn");

        // Sans SMTP configuré : pas d'e-mail, mais la plateforme le dit clairement
        assertThat(call(HttpMethod.GET, "/api/v1/auth/config", null, null, HttpStatus.OK).get("passwordResetByEmail")).isEqualTo(false);
        assertThat(call(HttpMethod.GET, "/api/v1/users/options", admin, null, HttpStatus.OK).get("emailEnabled")).isEqualTo(false);
        call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Fatou", "email", "fatou@test.sn", "role", "TREASURER", "sendEmail", true), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "inconnu@test.sn"), HttpStatus.ACCEPTED);   // même réponse, compte connu ou non
        call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "sessions@test.sn"), HttpStatus.ACCEPTED);
        call(HttpMethod.POST, "/api/v1/auth/reset-password", null, Map.of("token", "jeton-bidon", "newPassword", "NouveauMdp#2027"), HttpStatus.UNPROCESSABLE_ENTITY);

        // Révocation immédiate : désactivation, réactivation (le vieux jeton ne ressuscite pas), « déconnecter partout », changement de rôle
        Map<String, Object> created = call(HttpMethod.POST, "/api/v1/users", admin,
                Map.of("fullName", "Fatou Trésorière", "email", "fatou@test.sn", "role", "TREASURER", "sendEmail", false), HttpStatus.CREATED);
        String id = (String) ((Map<String, Object>) created.get("user")).get("id");
        Map<String, Object> first = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "fatou@test.sn", "password", created.get("temporaryPassword")), HttpStatus.OK);
        String t1 = (String) call(HttpMethod.POST, "/api/v1/account/password", (String) first.get("token"),
                Map.of("currentPassword", created.get("temporaryPassword"), "newPassword", "NouveauMdp#2027"), HttpStatus.OK).get("token");
        call(HttpMethod.GET, "/api/v1/tontines", t1, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/users/" + id + "/status", admin, Map.of("status", "DISABLED"), HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/tontines", t1, null, HttpStatus.UNAUTHORIZED);   // immédiat : pas d'attente de l'expiration
        call(HttpMethod.POST, "/api/v1/users/" + id + "/status", admin, Map.of("status", "ACTIVE"), HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/tontines", t1, null, HttpStatus.UNAUTHORIZED);   // réactiver ne ressuscite pas l'ancien jeton
        String t2 = (String) call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "fatou@test.sn", "password", "NouveauMdp#2027"), HttpStatus.OK).get("token");
        call(HttpMethod.GET, "/api/v1/tontines", t2, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/users/" + id + "/revoke-sessions", admin, null, HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/tontines", t2, null, HttpStatus.UNAUTHORIZED);
        String t3 = (String) call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "fatou@test.sn", "password", "NouveauMdp#2027"), HttpStatus.OK).get("token");
        call(HttpMethod.POST, "/api/v1/users/" + id + "/role", admin, Map.of("role", "SECRETARY"), HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/tontines", t3, null, HttpStatus.UNAUTHORIZED);   // la personne se reconnecte avec ses nouveaux droits
        // Changer son mot de passe révoque les autres sessions
        String t4 = (String) call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "fatou@test.sn", "password", "NouveauMdp#2027"), HttpStatus.OK).get("token");
        String t5 = (String) call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "fatou@test.sn", "password", "NouveauMdp#2027"), HttpStatus.OK).get("token");
        call(HttpMethod.POST, "/api/v1/account/password", t4, Map.of("currentPassword", "NouveauMdp#2027", "newPassword", "EncoreUnAutre#2028"), HttpStatus.OK);
        call(HttpMethod.GET, "/api/v1/tontines", t5, null, HttpStatus.UNAUTHORIZED);

        // Compte membre relié à une fiche
        Map<String, Object> member = call(HttpMethod.POST, "/api/v1/members", admin, Map.of("firstName", "Awa", "lastName", "Diop", "phone", "771234567"), HttpStatus.CREATED);
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", admin, Map.of("name", "Espace", "type", "ROTATIVE", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().minusMonths(2).toString()), HttpStatus.CREATED);
        String tontineId = (String) t.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/participants", admin, Map.of("memberId", member.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/status", admin, Map.of("status", "ACTIVE"), HttpStatus.OK);
        http.exchange("/api/v1/tontines/" + tontineId + "/installments/generate", HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 3), authJson(admin)), List.class);

        Map<String, Object> acc = call(HttpMethod.POST, "/api/v1/users", admin,
                Map.of("fullName", "Awa Diop", "email", "awa.membre@test.sn", "memberId", member.get("id"), "sendEmail", false), HttpStatus.CREATED);
        assertThat(((Map<String, Object>) acc.get("user")).get("role")).isEqualTo("MEMBER");
        assertThat(((Map<String, Object>) acc.get("user")).get("memberId")).isEqualTo(member.get("id"));
        call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Awa bis", "email", "awa2@test.sn", "memberId", member.get("id"), "sendEmail", false), HttpStatus.CONFLICT);   // une fiche = un compte
        String memberId = (String) ((Map<String, Object>) acc.get("user")).get("id");
        call(HttpMethod.POST, "/api/v1/users/" + memberId + "/role", admin, Map.of("role", "TREASURER"), HttpStatus.UNPROCESSABLE_ENTITY);   // le rôle d'un compte membre est figé

        Map<String, Object> ml = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "awa.membre@test.sn", "password", acc.get("temporaryPassword")), HttpStatus.OK);
        String mt = (String) call(HttpMethod.POST, "/api/v1/account/password", (String) ml.get("token"),
                Map.of("currentPassword", acc.get("temporaryPassword"), "newPassword", "MotDePasseMembre#1"), HttpStatus.OK).get("token");
        Map<String, Object> space = call(HttpMethod.GET, "/api/v1/me/space", mt, null, HttpStatus.OK);
        assertThat(space.get("linked")).isEqualTo(true);
        assertThat(((List<Object>) space.get("installments"))).hasSize(3);
        assertThat(((Number) space.get("totalDueXof")).longValue()).isEqualTo(30000L);
        // Un membre ne voit rien d'autre que son espace
        call(HttpMethod.GET, "/api/v1/tontines", mt, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.GET, "/api/v1/members", mt, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.GET, "/api/v1/users", mt, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.GET, "/api/v1/me/space", admin, null, HttpStatus.FORBIDDEN);   // l'espace est personnel : pas d'accès « par identifiant »
    }

    @Test
    @SuppressWarnings("unchecked")
    void rateLimiting_twoFactor_andMemberPayments() throws Exception {
        String admin = register("Association 2FA", "deuxfa@test.sn");
        String pwd = "MotDePasse#2026";

        // --- Limitation par IP + e-mail : 5 échecs, puis 429 avec Retry-After, même avec le BON mot de passe
        for (int i = 0; i < 5; i++) {
            call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "cible@test.sn", "password", "faux" + i), HttpStatus.UNAUTHORIZED);
        }
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> blocked = http.exchange("/api/v1/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "cible@test.sn", "password", "faux"), h), Map.class);
        assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotNull();
        // un autre e-mail depuis la même IP n'est pas verrouillé par ce couple
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "deuxfa@test.sn", "password", pwd), HttpStatus.OK);
        // mot de passe oublié : 6 demandes tolérées (limite de test), la suivante est refusée
        for (int i = 0; i < 6; i++) {
            call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "x" + i + "@test.sn"), HttpStatus.ACCEPTED);
        }
        call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "x7@test.sn"), HttpStatus.TOO_MANY_REQUESTS);

        // --- Double authentification
        assertThat(call(HttpMethod.GET, "/api/v1/account/2fa", admin, null, HttpStatus.OK).get("enabled")).isEqualTo(false);
        Map<String, Object> setup = call(HttpMethod.POST, "/api/v1/account/2fa/setup", admin, null, HttpStatus.OK);
        String secret = (String) setup.get("secret");
        assertThat((String) setup.get("otpauthUri")).startsWith("otpauth://totp/");
        call(HttpMethod.POST, "/api/v1/account/2fa/enable", admin, Map.of("code", "000000"), HttpStatus.UNPROCESSABLE_ENTITY);
        long step = sn.mbotaay.service.Totp.stepAt(System.currentTimeMillis() / 1000);
        Map<String, Object> enabled = call(HttpMethod.POST, "/api/v1/account/2fa/enable", admin,
                Map.of("code", sn.mbotaay.service.Totp.code(secret, step)), HttpStatus.OK);
        List<String> recovery = (List<String>) enabled.get("recoveryCodes");
        assertThat(recovery).hasSize(8);
        String admin2 = (String) ((Map<String, Object>) enabled.get("session")).get("token");
        call(HttpMethod.GET, "/api/v1/tontines", admin, null, HttpStatus.UNAUTHORIZED);   // l'ancienne session est révoquée
        call(HttpMethod.GET, "/api/v1/tontines", admin2, null, HttpStatus.OK);

        // La connexion ne donne plus de jeton d'accès, seulement un défi
        Map<String, Object> step1 = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "deuxfa@test.sn", "password", pwd), HttpStatus.OK);
        assertThat(step1.get("twoFactorRequired")).isEqualTo(true);
        assertThat(step1.get("token")).isNull();
        String challenge = (String) step1.get("challengeToken");
        call(HttpMethod.GET, "/api/v1/tontines", challenge, null, HttpStatus.UNAUTHORIZED);   // le défi n'ouvre aucune porte
        call(HttpMethod.POST, "/api/v1/auth/login/2fa", null, Map.of("challengeToken", challenge, "code", "000000"), HttpStatus.UNAUTHORIZED);
        // le code utilisé à l'activation ne peut pas être rejoué ; on utilise un code de secours (une seule fois)
        call(HttpMethod.POST, "/api/v1/auth/login/2fa", null, Map.of("challengeToken", challenge, "code", sn.mbotaay.service.Totp.code(secret, step)), HttpStatus.UNAUTHORIZED);
        Map<String, Object> done = call(HttpMethod.POST, "/api/v1/auth/login/2fa", null, Map.of("challengeToken", challenge, "code", recovery.get(0)), HttpStatus.OK);
        String admin3 = (String) done.get("token");
        call(HttpMethod.GET, "/api/v1/tontines", admin3, null, HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/auth/login/2fa", null, Map.of("challengeToken", challenge, "code", recovery.get(0)), HttpStatus.UNAUTHORIZED);   // code de secours déjà consommé
        assertThat(((Number) call(HttpMethod.GET, "/api/v1/account/2fa", admin3, null, HttpStatus.OK).get("recoveryCodesLeft")).intValue()).isEqualTo(7);

        // Désactivation : mot de passe + code exigés
        call(HttpMethod.POST, "/api/v1/account/2fa/disable", admin3, Map.of("password", "faux", "code", recovery.get(1)), HttpStatus.UNPROCESSABLE_ENTITY);
        String admin4 = (String) call(HttpMethod.POST, "/api/v1/account/2fa/disable", admin3, Map.of("password", pwd, "code", recovery.get(1)), HttpStatus.OK).get("token");
        assertThat(call(HttpMethod.GET, "/api/v1/account/2fa", admin4, null, HttpStatus.OK).get("enabled")).isEqualTo(false);
        assertThat(call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "deuxfa@test.sn", "password", pwd), HttpStatus.OK).get("token")).isNotNull();

        // Réinitialisation par l'administrateur (téléphone perdu)
        Map<String, Object> created = call(HttpMethod.POST, "/api/v1/users", admin4,
                Map.of("fullName", "Aïssatou", "email", "aissatou@test.sn", "role", "TREASURER", "sendEmail", false), HttpStatus.CREATED);
        String uid = (String) ((Map<String, Object>) created.get("user")).get("id");
        call(HttpMethod.POST, "/api/v1/users/" + uid + "/reset-2fa", admin4, null, HttpStatus.UNPROCESSABLE_ENTITY);   // 2FA pas active

        // --- Paiements et tours dans « Mes cotisations »
        Map<String, Object> member = call(HttpMethod.POST, "/api/v1/members", admin4, Map.of("firstName", "Binta", "lastName", "Sow", "phone", "771112233"), HttpStatus.CREATED);
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", admin4, Map.of("name", "Historique", "type", "ROTATIVE", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().minusMonths(2).toString()), HttpStatus.CREATED);
        String tontineId = (String) t.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/participants", admin4, Map.of("memberId", member.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/status", admin4, Map.of("status", "ACTIVE"), HttpStatus.OK);
        http.exchange("/api/v1/tontines/" + tontineId + "/installments/generate", HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 2), authJson(admin4)), List.class);
        Map<String, Object> acc = call(HttpMethod.POST, "/api/v1/users", admin4,
                Map.of("fullName", "Binta Sow", "email", "binta@test.sn", "memberId", member.get("id"), "sendEmail", false), HttpStatus.CREATED);
        Map<String, Object> ml = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "binta@test.sn", "password", acc.get("temporaryPassword")), HttpStatus.OK);
        String mt = (String) call(HttpMethod.POST, "/api/v1/account/password", (String) ml.get("token"),
                Map.of("currentPassword", acc.get("temporaryPassword"), "newPassword", "MotDePasseMembre#2"), HttpStatus.OK).get("token");
        Map<String, Object> before = call(HttpMethod.GET, "/api/v1/me/space", mt, null, HttpStatus.OK);
        assertThat((List<Object>) before.get("payments")).isEmpty();

        List<Map<String, Object>> installments = http.exchange("/api/v1/tontines/" + tontineId + "/installments", HttpMethod.GET,
                new HttpEntity<>(authJson(admin4)), List.class).getBody();
        Map<String, Object> first = installments.get(0);
        Map<String, Object> pay = call(HttpMethod.POST, "/api/v1/payments", admin4,
                Map.of("installmentId", first.get("id"), "amountXof", 10000, "method", "CASH"), HttpStatus.CREATED);
        Map<String, Object> after = call(HttpMethod.GET, "/api/v1/me/space", mt, null, HttpStatus.OK);
        List<Map<String, Object>> pays = (List<Map<String, Object>>) after.get("payments");
        assertThat(pays).hasSize(1);
        assertThat(((Number) pays.get(0).get("amountXof")).longValue()).isEqualTo(10000L);
        assertThat(pays.get(0)).doesNotContainKeys("recordedBy", "providerRef", "note");
        assertThat(pays.get(0).get("tontineName")).isEqualTo("Historique");
        assertThat(pay.get("id")).isEqualTo(pays.get(0).get("id"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void sharedCounters_blocksVisibleToAdmin_andLiftable() {
        String adminA = register("Association Blocages A", "blocages-a@test.sn");
        String adminB = register("Association Blocages B", "blocages-b@test.sn");
        String good = "MotDePasse#2026";

        // 5 échecs sur le compte A, puis refus même avec le BON mot de passe (compteur stocké en base, pas en mémoire)
        for (int i = 0; i < 5; i++) {
            call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "blocages-a@test.sn", "password", "faux" + i), HttpStatus.UNAUTHORIZED);
        }
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "blocages-a@test.sn", "password", good), HttpStatus.TOO_MANY_REQUESTS);

        // L'administrateur de A voit le blocage ; celui de B n'en voit aucun (cloisonnement par association)
        ResponseEntity<List> mine = http.exchange("/api/v1/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(adminA)), List.class);
        assertThat(mine.getBody()).hasSize(1);
        Map<String, Object> block = (Map<String, Object>) mine.getBody().get(0);
        assertThat(block.get("kind")).isEqualTo("LOGIN");
        assertThat(block.get("email")).isEqualTo("blocages-a@test.sn");
        assertThat(((Number) block.get("retryAfterSeconds")).intValue()).isGreaterThan(0);
        assertThat(http.exchange("/api/v1/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(adminB)), List.class).getBody()).isEmpty();
        // B ne peut pas lever le blocage de A
        call(HttpMethod.POST, "/api/v1/security/blocks/unblock", adminB, Map.of("kind", "LOGIN", "key", block.get("key")), HttpStatus.NOT_FOUND);

        // A le lève : la connexion fonctionne à nouveau
        call(HttpMethod.POST, "/api/v1/security/blocks/unblock", adminA, Map.of("kind", "LOGIN", "key", block.get("key")), HttpStatus.NO_CONTENT);
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "blocages-a@test.sn", "password", good), HttpStatus.OK);
        assertThat(http.exchange("/api/v1/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(adminA)), List.class).getBody()).isEmpty();

        // Les échecs de code 2FA restent comptés même quand la requête échoue et annule sa transaction
        String tokenA = (String) call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", "blocages-a@test.sn", "password", good), HttpStatus.OK).get("token");
        String secret = (String) call(HttpMethod.POST, "/api/v1/account/2fa/setup", tokenA, null, HttpStatus.OK).get("secret");
        for (int i = 0; i < 5; i++) {
            call(HttpMethod.POST, "/api/v1/account/2fa/enable", tokenA, Map.of("code", "00000" + i), HttpStatus.UNPROCESSABLE_ENTITY);
        }
        long step = sn.mbotaay.service.Totp.stepAt(System.currentTimeMillis() / 1000);
        call(HttpMethod.POST, "/api/v1/account/2fa/enable", tokenA, Map.of("code", sn.mbotaay.service.Totp.code(secret, step)), HttpStatus.TOO_MANY_REQUESTS);
        ResponseEntity<List> tf = http.exchange("/api/v1/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(adminA)), List.class);
        assertThat(tf.getBody()).hasSize(1);
        assertThat(((Map<String, Object>) tf.getBody().get(0)).get("kind")).isEqualTo("TWO_FACTOR");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void platformOwner_seesIpOnlyBlocks_andCanLiftThem() {
        String org = register("Association Plateforme", "plat-org@test.sn");
        String owner = (String) call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("email", "plateforme@test.sn", "password", "PlateformeTest#2026"), HttpStatus.OK).get("token");

        // Une adresse IP qui abuse de « mot de passe oublié » est bloquée (aucun compte n'est visé)
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        for (int i = 0; i < 10; i++) {
            http.exchange("/api/v1/auth/forgot-password", HttpMethod.POST, new HttpEntity<>(Map.of("email", "z" + i + "@test.sn"), h), Map.class);
        }
        call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "z@test.sn"), HttpStatus.TOO_MANY_REQUESTS);

        // Le propriétaire le voit (sans compte associé) ; un administrateur d'association n'a pas accès à cette vue
        List<Map<String, Object>> all = http.exchange("/api/v1/platform/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(owner)), List.class).getBody();
        Map<String, Object> ipBlock = all.stream().filter(b -> "forgot".equals(b.get("bucket"))).findFirst().orElseThrow();
        assertThat(ipBlock.get("email")).isNull();
        assertThat(ipBlock.get("ip")).isNotNull();
        assertThat(all).noneMatch(b -> String.valueOf(b.get("bucket")).startsWith("alert_"));
        call(HttpMethod.GET, "/api/v1/platform/security/blocks", org, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.POST, "/api/v1/platform/security/blocks/unblock", org, Map.of("bucket", "forgot", "key", ipBlock.get("key")), HttpStatus.FORBIDDEN);
        // L'administrateur d'association ne voit pas ce blocage dans SA vue (aucun de ses comptes n'est visé)
        assertThat(http.exchange("/api/v1/security/blocks", HttpMethod.GET, new HttpEntity<>(authJson(org)), List.class).getBody()).isEmpty();

        // Levée : « mot de passe oublié » refonctionne ; un type inconnu est refusé
        call(HttpMethod.POST, "/api/v1/platform/security/blocks/unblock", owner, Map.of("bucket", "alert_login", "key", "x"), HttpStatus.UNPROCESSABLE_ENTITY);
        call(HttpMethod.POST, "/api/v1/platform/security/blocks/unblock", owner, Map.of("bucket", "forgot", "key", ipBlock.get("key")), HttpStatus.NO_CONTENT);
        call(HttpMethod.POST, "/api/v1/auth/forgot-password", null, Map.of("email", "z@test.sn"), HttpStatus.ACCEPTED);
        // Remise à zéro : les autres tests comptent leurs propres appels « mot de passe oublié » depuis la même adresse
        call(HttpMethod.POST, "/api/v1/platform/security/blocks/unblock", owner, Map.of("bucket", "forgot", "key", ipBlock.get("key")), HttpStatus.NO_CONTENT);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void advances_overpaymentIsCarriedToNextInstallments_andReversedExactly() {
        String token = register("Association Avances", "avances@test.sn");
        Map<String, Object> awa = call(HttpMethod.POST, "/api/v1/members", token, Map.of("firstName", "Awa", "lastName", "Ndiaye", "phone", "771110000"), HttpStatus.CREATED);
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", token, Map.of("name", "Avances", "type", "MONTHLY", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().toString()), HttpStatus.CREATED);
        String tontineId = (String) t.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/participants", token, Map.of("memberId", awa.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/status", token, Map.of("status", "ACTIVE"), HttpStatus.OK);
        http.exchange("/api/v1/tontines/" + tontineId + "/installments/generate", HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 3), authJson(token)), List.class);
        java.util.function.Supplier<List<Map<String, Object>>> inst = () -> http.exchange("/api/v1/tontines/" + tontineId + "/installments",
                HttpMethod.GET, new HttpEntity<>(authJson(token)), List.class).getBody();
        String c1 = (String) inst.get().get(0).get("id");

        // Au-delà du total restant dû (3 x 10 000) : refusé, rien n'est enregistré
        call(HttpMethod.POST, "/api/v1/payments", token, Map.of("installmentId", c1, "amountXof", 30001, "method", "CASH"), HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(balance(token, tontineId)).isEqualTo(0);

        // 25 000 sur le cycle 1 : cycle 1 soldé (10 000), cycle 2 soldé (10 000), cycle 3 partiel (5 000) ; UN reçu, UNE écriture de 25 000
        Map<String, Object> pay = call(HttpMethod.POST, "/api/v1/payments", token, Map.of("installmentId", c1, "amountXof", 25000, "method", "CASH"), HttpStatus.CREATED);
        assertThat(balance(token, tontineId)).isEqualTo(25000);
        assertThat(((Number) pay.get("advanceXof")).longValue()).isEqualTo(15000L);
        List<Map<String, Object>> parts = (List<Map<String, Object>>) pay.get("allocations");
        assertThat(parts).hasSize(3);
        assertThat(parts.stream().mapToLong(a -> ((Number) a.get("amountXof")).longValue()).sum()).isEqualTo(25000L);
        List<Map<String, Object>> after = inst.get();
        assertThat(after.stream().map(i -> i.get("status"))).containsExactly("PAID", "PAID", "PARTIAL");
        assertThat(((Number) after.get(2).get("amountPaidXof")).longValue()).isEqualTo(5000L);

        // Le reste dû est maintenant de 5 000 : 5 001 refusé, 5 000 accepté
        String c3 = (String) after.get(2).get("id");
        call(HttpMethod.POST, "/api/v1/payments", token, Map.of("installmentId", c3, "amountXof", 5001, "method", "CASH"), HttpStatus.UNPROCESSABLE_ENTITY);
        // On ne peut pas viser une échéance déjà soldée
        call(HttpMethod.POST, "/api/v1/payments", token, Map.of("installmentId", c1, "amountXof", 1000, "method", "CASH"), HttpStatus.UNPROCESSABLE_ENTITY);

        // Contrepassation : TOUT est défait à l'identique, sur les trois échéances ; le solde revient à zéro
        call(HttpMethod.POST, "/api/v1/payments/" + pay.get("id") + "/reverse", token, Map.of("reason", "Erreur de montant"), HttpStatus.OK);
        assertThat(balance(token, tontineId)).isEqualTo(0);
        assertThat(inst.get().stream().map(i -> i.get("status"))).containsExactly("PENDING", "PENDING", "PENDING");
        assertThat(inst.get().stream().mapToLong(i -> ((Number) i.get("amountPaidXof")).longValue()).sum()).isEqualTo(0L);

        // Mobile money : en attente, rien n'est réparti avant la confirmation de l'opérateur
        Map<String, Object> wave = call(HttpMethod.POST, "/api/v1/payments", token,
                Map.of("installmentId", c1, "amountXof", 15000, "method", "WAVE", "providerRef", "TX-AV-1"), HttpStatus.CREATED);
        assertThat((List<?>) wave.get("allocations")).isEmpty();
        assertThat(inst.get().stream().mapToLong(i -> ((Number) i.get("amountPaidXof")).longValue()).sum()).isEqualTo(0L);
        Map<String, Object> done = call(HttpMethod.POST, "/api/v1/payments/" + wave.get("id") + "/reconcile", token, Map.of("providerRef", "TX-AV-1"), HttpStatus.OK);
        assertThat(((List<?>) done.get("allocations"))).hasSize(2);
        assertThat(inst.get().stream().map(i -> i.get("status"))).containsExactly("PAID", "PARTIAL", "PENDING");
        assertThat(balance(token, tontineId)).isEqualTo(15000);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void penalties_scheduledProposals_validation_andMotivatedExemptionWithFourEyes() {
        String admin = register("Association Penalites", "penalites@test.sn");
        Map<String, Object> awa = call(HttpMethod.POST, "/api/v1/members", admin, Map.of("firstName", "Awa", "lastName", "Sarr", "phone", "771119999"), HttpStatus.CREATED);
        Map<String, Object> t = call(HttpMethod.POST, "/api/v1/tontines", admin, Map.of("name", "Retards", "type", "MONTHLY", "frequency", "MONTHLY",
                "contributionAmountXof", 10000, "startDate", LocalDate.now().minusMonths(2).toString(),
                "penaltyRule", Map.of("type", "FIXED", "value", 500, "period", "DAILY", "graceDays", 0, "maxPeriods", 0)), HttpStatus.CREATED);
        String tontineId = (String) t.get("id");
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/participants", admin, Map.of("memberId", awa.get("id")), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/tontines/" + tontineId + "/status", admin, Map.of("status", "ACTIVE"), HttpStatus.OK);
        http.exchange("/api/v1/tontines/" + tontineId + "/installments/generate", HttpMethod.POST, new HttpEntity<>(Map.of("cycles", 3), authJson(admin)), List.class);

        // Équipe : un trésorier (propose) et un président (second regard)
        Map<String, Object> tr = call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Tresor", "email", "tresor.pen@test.sn", "role", "TREASURER"), HttpStatus.CREATED);
        Map<String, Object> pr = call(HttpMethod.POST, "/api/v1/users", admin, Map.of("fullName", "Presi", "email", "presi.pen@test.sn", "role", "PRESIDENT"), HttpStatus.CREATED);
        java.util.function.BiFunction<String, Map<String, Object>, String> firstLogin = (email, created) -> {
            Map<String, Object> l = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("email", email, "password", created.get("temporaryPassword")), HttpStatus.OK);
            return (String) call(HttpMethod.POST, "/api/v1/account/password", (String) l.get("token"),
                    Map.of("currentPassword", created.get("temporaryPassword"), "newPassword", "MotDePasse#Pen1"), HttpStatus.OK).get("token");
        };
        String treasurer = firstLogin.apply("tresor.pen@test.sn", tr);
        String president = firstLogin.apply("presi.pen@test.sn", pr);

        // Calcul (celui de la tâche de nuit) : une proposition par échéance en retard, idempotent
        Map<String, Object> run = call(HttpMethod.POST, "/api/v1/penalties/recalculate", treasurer, null, HttpStatus.OK);
        assertThat(((Number) run.get("created")).intValue()).isGreaterThanOrEqualTo(1);
        Map<String, Object> again = call(HttpMethod.POST, "/api/v1/penalties/recalculate", treasurer, null, HttpStatus.OK);
        assertThat(((Number) again.get("created")).intValue()).isEqualTo(0);
        java.util.function.Function<String, List<Map<String, Object>>> list = (tok) -> http.exchange("/api/v1/penalties", HttpMethod.GET,
                new HttpEntity<>(authJson(tok)), List.class).getBody();
        List<Map<String, Object>> proposals = list.apply(treasurer);
        assertThat(proposals).hasSizeGreaterThanOrEqualTo(2);
        assertThat(proposals.stream().map(p -> p.get("status")).distinct()).containsExactly("PROPOSED");
        String p1 = (String) proposals.get(0).get("id");
        long amount = ((Number) proposals.get(0).get("amountXof")).longValue();
        String p2 = (String) proposals.get(1).get("id");
        Object amount2 = proposals.get(1).get("amountXof");

        // Droits : le trésorier propose mais ne valide pas
        call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/validate", treasurer, Map.of("amountXof", amount), HttpStatus.FORBIDDEN);
        // Validation : le montant affiché doit être celui qui est appliqué
        call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/validate", president, Map.of("amountXof", amount + 1), HttpStatus.CONFLICT);
        Map<String, Object> applied = call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/validate", president, Map.of("amountXof", amount), HttpStatus.OK);
        assertThat(applied.get("status")).isEqualTo("APPLIED");
        call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/validate", president, Map.of("amountXof", amount), HttpStatus.UNPROCESSABLE_ENTITY);   // déjà appliquée
        call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/exemption", treasurer, Map.of("reason", "Trop tard, c'est figé"), HttpStatus.UNPROCESSABLE_ENTITY);

        // Exonération motivée : motif obligatoire, puis second regard obligatoire
        call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption", treasurer, Map.of("reason", "ok"), HttpStatus.BAD_REQUEST);
        Map<String, Object> asked = call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption", treasurer, Map.of("reason", "Hospitalisée ce mois-ci"), HttpStatus.OK);
        assertThat(asked.get("status")).isEqualTo("EXEMPTION_REQUESTED");
        assertThat(asked.get("exemptionReason")).isEqualTo("Hospitalisée ce mois-ci");
        call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption/approve", treasurer, null, HttpStatus.FORBIDDEN);
        // Le recalcul ne touche pas une demande en cours
        call(HttpMethod.POST, "/api/v1/penalties/recalculate", treasurer, null, HttpStatus.OK);
        assertThat(list.apply(treasurer).stream().filter(p -> p2.equals(p.get("id"))).findFirst().get().get("amountXof")).isEqualTo(amount2);
        // Refus : retour à « proposée »
        call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption/reject", president, Map.of("reason", "Pas de justificatif"), HttpStatus.OK);
        assertThat(list.apply(treasurer).stream().filter(p -> p2.equals(p.get("id"))).findFirst().get().get("status")).isEqualTo("PROPOSED");
        // Nouvelle demande faite par le président : il ne peut pas l'approuver lui-même, l'administrateur oui
        call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption", president, Map.of("reason", "Décès dans la famille"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption/approve", president, null, HttpStatus.UNPROCESSABLE_ENTITY);
        Map<String, Object> exempted = call(HttpMethod.POST, "/api/v1/penalties/" + p2 + "/exemption/approve", admin, null, HttpStatus.OK);
        assertThat(exempted.get("status")).isEqualTo("EXEMPTED");

        // Le membre ne voit que les pénalités appliquées
        Map<String, Object> acc = call(HttpMethod.POST, "/api/v1/users", admin,
                Map.of("fullName", "Awa Sarr", "email", "awa.pen@test.sn", "memberId", awa.get("id"), "sendEmail", false), HttpStatus.CREATED);
        String mt = firstLogin.apply("awa.pen@test.sn", acc);
        call(HttpMethod.GET, "/api/v1/penalties", mt, null, HttpStatus.FORBIDDEN);
        Map<String, Object> space = call(HttpMethod.GET, "/api/v1/me/space", mt, null, HttpStatus.OK);
        List<Map<String, Object>> mine = (List<Map<String, Object>>) space.get("penalties");
        assertThat(mine).hasSize(1);
        assertThat(((Number) mine.get(0).get("amountXof")).longValue()).isEqualTo(amount);
        assertThat(((Number) space.get("totalPenaltiesXof")).longValue()).isEqualTo(amount);

        // Isolation : une autre association ne voit rien
        String other = register("Association Voisine", "voisine.pen@test.sn");
        assertThat(list.apply(other)).isEmpty();
        call(HttpMethod.POST, "/api/v1/penalties/" + p1 + "/validate", other, Map.of("amountXof", amount), HttpStatus.NOT_FOUND);
    }

    private long balance(String token, String tontineId) {
        Map<String, Object> b = call(HttpMethod.GET, "/api/v1/tontines/" + tontineId + "/balance", token, null, HttpStatus.OK);
        return ((Number) b.get("balanceXof")).longValue();
    }

    private HttpHeaders authJson(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setBearerAuth(token);
        return h;
    }
}
