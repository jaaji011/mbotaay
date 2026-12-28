package sn.mbotaay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import tools.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import sn.mbotaay.service.RegistrationEmailCodeService;

/** Parcours HTTP sur une base PostgreSQL jetable explicitement fournie par le lanceur. */
@Testcontainers
@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MemberContributionValidationIT {
    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("mbotaay_validation")
            .withUsername("test_owner")
            .withPassword("test-owner-password")
            .withInitScript("test-init.sql");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", () -> "mbotaay_app");
        r.add("spring.datasource.password", () -> "app-test-password");
        r.add("spring.flyway.url", postgres::getJdbcUrl);
        r.add("spring.flyway.user", postgres::getUsername);
        r.add("spring.flyway.password", postgres::getPassword);
        r.add("app.jwt.secret", () -> "integration-test-secret-integration-test-secret");
        r.add("app.rate-limit.enabled", () -> "false");
        r.add("app.mail.enabled", () -> "false");
        r.add("app.penalties.cron", () -> "-");
        r.add("app.reminders.cron", () -> "-");
        r.add("app.billing.lifecycle-cron", () -> "-");
        r.add("app.notifications.outbox-cron", () -> "-");
    }

    @Autowired TestRestTemplate http;
    @MockitoBean RegistrationEmailCodeService registrationCodes;
    @MockitoBean sn.mbotaay.service.MailService mail;

    @BeforeEach
    void mockEmailVerification() {
        when(registrationCodes.consume(anyString(), anyString())).thenReturn("VALID");
    }

    JsonNode call(HttpMethod method, String path, String token, Object body, int status) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        var response = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertThat(response.getStatusCode().value()).as("%s %s : %s", method, path, response.getBody())
                .isEqualTo(status);
        return response.getBody();
    }

    JsonNode post(String path, String token, Object body, int status) {
        return call(HttpMethod.POST, path, token, body, status);
    }

    JsonNode get(String path, String token, int status) {
        return call(HttpMethod.GET, path, token, null, status);
    }

    String register(String name, String email) {
        return post("/api/v1/auth/register", null, Map.of("organizationName", name,
                "adminFullName", "Admin " + name, "email", email, "verificationCode", "123456",
                "password", "MotDePasse#2026"), 201).path("token").asText();
    }

    String memberToken(String admin, String memberId, String email, String phone) {
        JsonNode account = post("/api/v1/users", admin, Map.of("fullName", "Membre test", "email", email,
                "phone", phone, "memberId", memberId, "sendEmail", false), 201);
        String password = account.path("temporaryPassword").asText();
        String token = post("/api/v1/auth/login", null, Map.of("email", email, "password", password), 200)
                .path("token").asText();
        return post("/api/v1/account/password", token, Map.of("currentPassword", password,
                "newPassword", "MotDePasseMembre#1"), 200).path("token").asText();
    }

    @Test
    void monthlyVisibilityPaymentsAndIsolation() {
        String admin = register("Association A", "admin-a@validation.test");
        String other = register("Association B", "admin-b@validation.test");
        String a = post("/api/v1/members", admin, Map.of("firstName", "Awa", "lastName", "Diop",
                "phone", "771234567"), 201).path("id").asText();
        String b = post("/api/v1/members", admin, Map.of("firstName", "Fatou", "lastName", "Ba",
                "phone", "781234567"), 201).path("id").asText();
        LocalDate month = LocalDate.now(ZoneId.of("Africa/Dakar")).withDayOfMonth(1);
        String tontine = post("/api/v1/tontines", admin, Map.of("name", "Fixe mensuelle",
                "type", "FIXED", "frequency", "MONTHLY", "contributionAmountXof", 5000,
                "startDate", month.minusMonths(1).toString()), 201).path("id").asText();
        post("/api/v1/tontines/" + tontine + "/participants/bulk", admin, Map.of("memberIds", new String[]{a,b}), 201);
        post("/api/v1/tontines/" + tontine + "/status", admin, Map.of("status", "ACTIVE"), 200);
        JsonNode cycles = post("/api/v1/tontines/" + tontine + "/installments/generate", admin, Map.of("cycles", 3), 201);
        assertThat(cycles.size()).as("trois cycles pour deux membres").isEqualTo(6);
        String currentA = null, currentB = null, previousA = null;
        for (JsonNode cycle : cycles) {
            LocalDate date = LocalDate.parse(cycle.path("dueDate").asText());
            String member = cycle.path("memberId").asText();
            if (date.getYear() == month.getYear() && date.getMonth() == month.getMonth()) {
                if (member.equals(a)) currentA = cycle.path("id").asText();
                if (member.equals(b)) currentB = cycle.path("id").asText();
            } else if (member.equals(a) && date.isBefore(month)) previousA = cycle.path("id").asText();
        }
        assertThat(currentA).isNotNull();
        assertThat(currentB).isNotNull();
        assertThat(previousA).isNotNull();
        String member = memberToken(admin, a, "awa@validation.test", "771234567");
        JsonNode space = get("/api/v1/me/space", member, 200);
        assertThat(space.path("installments").size()).as("seul le mois courant est affiché").isEqualTo(1);
        assertThat(space.path("installments").get(0).path("id").asText()).isEqualTo(currentA);
        get("/api/v1/members", member, 403);
        get("/api/v1/me/space", null, 401);
        post("/api/v1/payments", member, Map.of("installmentId", currentA, "amountXof", 5000, "method", "CASH"), 403);
        post("/api/v1/payments", other, Map.of("installmentId", currentA, "amountXof", 5000, "method", "CASH"), 404);
        post("/api/v1/payments", admin, Map.of("installmentId", previousA, "amountXof", 5000, "method", "CASH"), 201);
        assertThat(get("/api/v1/me/space", member, 200).path("installments").get(0).path("amountPaidXof").asLong())
                .as("un paiement ancien ne solde pas le mois courant").isZero();
        JsonNode cash = post("/api/v1/payments", admin, Map.of("installmentId", currentA, "amountXof", 5000, "method", "CASH"), 201);
        assertThat(cash.path("status").asText()).isEqualTo("CONFIRMED");
        JsonNode wave = post("/api/v1/payments", admin, Map.of("installmentId", currentB, "amountXof", 5000,
                "method", "WAVE", "providerRef", "TEST-WAVE-001"), 201);
        assertThat(wave.path("status").asText()).isEqualTo("PENDING_VERIFICATION");
        JsonNode community = get("/api/v1/me/community-installments", member, 200).path("content");
        assertThat(community.size()).isEqualTo(2);
        for (JsonNode row : community) {
            if (row.path("memberName").asText().equals("Awa Diop")) {
                assertThat(row.path("status").asText()).isEqualTo("PAID");
                assertThat(row.path("amountPaidXof").asLong()).isEqualTo(5000);
            } else {
                assertThat(row.path("amountPaidXof").asLong()).isZero();
            }
        }
        String waveId = wave.path("id").asText();
        post("/api/v1/payments/" + waveId + "/reconcile", admin, Map.of("providerRef", "TEST-WAVE-001"), 200);
        community = get("/api/v1/me/community-installments", member, 200).path("content");
        for (JsonNode row : community) assertThat(row.path("status").asText()).isEqualTo("PAID");
        assertThat(get("/api/v1/me/space", member, 200).path("installments").get(0).path("status").asText()).isEqualTo("PAID");
        post("/api/v1/payments/" + cash.path("id").asText() + "/reverse", admin, Map.of("reason", "Erreur de saisie"), 200);
        assertThat(get("/api/v1/me/space", member, 200).path("installments").get(0).path("amountPaidXof").asLong()).isZero();
        assertThat(get("/api/v1/me/community-contributions", member, 200).path("linked").asBoolean()).isTrue();
    }

    @Test
    void temporaryPasswordCannotAccessOtherRoutes() {
        String admin = register("Association sécurité", "security-admin@validation.test");
        post("/api/v1/members", admin, Map.of("firstName","Fatou","lastName","Diop","phone","771234567"),201);
        JsonNode account = post("/api/v1/users", admin, Map.of("fullName","Trésorier",
                "email","security-user@validation.test","phone","781234567","role","TREASURER","sendEmail",false),201);
        String password = account.path("temporaryPassword").asText();
        String token = post("/api/v1/auth/login", null, Map.of("email","security-user@validation.test",
                "password",password),200).path("token").asText();
        get("/api/v1/search?q=Fatou", token, 403);
        get("/api/v1/organization/branding", token, 403);
        get("/api/v1/me/permissions", token, 403);
        String full = post("/api/v1/account/password", token, Map.of("currentPassword",password,
                "newPassword","MotDePasseSecurise#2026"),200).path("token").asText();
        assertThat(get("/api/v1/search?q=Fatou", full, 200).toString()).contains("Fatou Diop");
    }
    @Test
    void adminLoginRequiresSingleUseEmailCode() throws Exception {
        register("Association code", "admin-code@validation.test");
        org.mockito.Mockito.when(mail.enabled()).thenReturn(true);
        JsonNode login = post("/api/v1/auth/login", null, Map.of("email","admin-code@validation.test",
                "password","MotDePasse#2026"),200);
        assertThat(login.path("token").isMissingNode()).isTrue();
        String challenge = login.path("challengeToken").asText();
        assertThat(challenge).isNotBlank();
        var body = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("admin-code@validation.test"),
                org.mockito.ArgumentMatchers.anyString(), body.capture());
        var matcher = java.util.regex.Pattern.compile("[0-9]{6}").matcher(body.getValue());
        assertThat(matcher.find()).isTrue();
        String code = matcher.group();
        String wrong = code.equals("000000") ? "111111" : "000000";
        post("/api/v1/auth/login/admin-code", null, Map.of("challengeToken",challenge,"code",wrong),401);
        JsonNode session = post("/api/v1/auth/login/admin-code", null, Map.of("challengeToken",challenge,"code",code),200);
        assertThat(session.path("token").asText()).isNotBlank();
        post("/api/v1/auth/login/admin-code", null, Map.of("challengeToken",challenge,"code",code),401);
        post("/api/v1/auth/login/admin-code", null, Map.of("challengeToken","invalid","code",code),401);
        JsonNode second = post("/api/v1/auth/login", null, Map.of("email","admin-code@validation.test",
                "password","MotDePasse#2026"),200);
        org.mockito.Mockito.verify(mail, org.mockito.Mockito.times(2)).send(
                org.mockito.ArgumentMatchers.eq("admin-code@validation.test"),
                org.mockito.ArgumentMatchers.anyString(), body.capture());
        var secondCode = java.util.regex.Pattern.compile("[0-9]{6}").matcher(body.getValue());
        assertThat(secondCode.find()).isTrue();
        try (var connection = java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword());
             var statement = connection.prepareStatement(
                     "update registration_email_code set expires_at=now()-interval '1 second' where email=?")) {
            statement.setString(1, "admin-login:" + session.path("userId").asText());
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
        post("/api/v1/auth/login/admin-code", null, Map.of("challengeToken",second.path("challengeToken").asText(),
                "code",secondCode.group()),401);
    }

    @Test
    void subscriptionPlanWritesRequirePlatformDatabaseContext() throws Exception {
        try (var connection = java.sql.DriverManager.getConnection(postgres.getJdbcUrl(),
                "mbotaay_app", "app-test-password")) {
            connection.setAutoCommit(false);
            try {
                try (var context = connection.prepareStatement("select set_config('app.platform_admin', ?, true)")) {
                    context.setString(1, "false");
                    context.execute();
                }
                try (var read = connection.prepareStatement("select price_xof from subscription_plan where code='MONTHLY'")) {
                    try (var rows = read.executeQuery()) { assertThat(rows.next()).isTrue(); }
                }
                try (var privileges = connection.prepareStatement(
                        "select has_table_privilege(current_user,'subscription_plan','INSERT')")) {
                    try (var rows = privileges.executeQuery()) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getBoolean(1)).as("le rôle applicatif ne peut pas insérer de forfait").isFalse();
                    }
                }
                try (var update = connection.prepareStatement(
                        "update subscription_plan set price_xof=price_xof+1 where code='MONTHLY'")) {
                    assertThat(update.executeUpdate()).as("contexte association : aucun forfait modifié").isZero();
                }
                try (var context = connection.prepareStatement("select set_config('app.platform_admin', ?, true)")) {
                    context.setString(1, "true");
                    context.execute();
                }
                try (var update = connection.prepareStatement(
                        "update subscription_plan set price_xof=price_xof+1 where code='MONTHLY'")) {
                    assertThat(update.executeUpdate()).as("contexte plateforme : forfait modifiable").isEqualTo(1);
                }
            } finally {
                connection.rollback();
            }
        }
    }

}
