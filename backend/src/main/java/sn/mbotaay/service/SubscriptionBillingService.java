package sn.mbotaay.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

/** Facturation d'abonnement et activation après enregistrement explicite d'un paiement vérifié. */
@Service
public class SubscriptionBillingService {

    public record PlanOption(String code, String name, String billingPeriod, long priceXof) {}
    public record Invoice(UUID id, UUID organizationId, String organizationName, String invoiceNumber,
                          String planCode, String planName, String billingPeriod, long amountXof, String status,
                          Instant dueAt, Instant periodStartsAt, Instant periodEndsAt, String paymentReference,
                          Instant issuedAt, Instant paidAt) {}
    private record Plan(String code, String name, String billingPeriod, long priceXof, UUID id) {}
    private record CurrentSubscription(UUID id, String status, Instant startsAt, Instant endsAt) {}

    private final JdbcTemplate jdbc;
    private final WaveCheckoutClient wave;

    public SubscriptionBillingService(JdbcTemplate jdbc, WaveCheckoutClient wave) {
        this.jdbc = jdbc;
        this.wave = wave;
    }

    @Transactional(readOnly = true)
    public List<PlanOption> plans() {
        return jdbc.query("""
                select code, name, billing_period, price_xof from subscription_plan
                 where active and billing_period <> 'TRIAL' order by price_xof, code
                """, (rs, i) -> new PlanOption(rs.getString("code"), rs.getString("name"),
                rs.getString("billing_period"), rs.getLong("price_xof")));
    }

    @Transactional(readOnly = true)
    public List<Invoice> invoicesForOrganization(UUID organizationId) {
        return jdbc.query(invoiceSelect() + " where i.organization_id = ? order by i.issued_at desc limit 100",
                (rs, i) -> invoice(rs), organizationId);
    }

    @Transactional(readOnly = true)
    public List<Invoice> recentInvoices() {
        return jdbc.query(invoiceSelect() + " order by i.issued_at desc limit 100", (rs, i) -> invoice(rs));
    }

    /** Émet une facture à la demande de l'association pour un forfait du catalogue. */
    @Transactional
    public Invoice issue(UUID organizationId, String planCode, UUID actorId) {
        List<UUID> organizations = jdbc.query("select id from organization where id = ? and status = 'ACTIVE' for update",
                (rs, i) -> rs.getObject("id", UUID.class), organizationId);
        if (organizations.isEmpty()) throw new BusinessRuleException("Cette association n'est pas active.");
        List<Plan> plans = jdbc.query("""
                select id, code, name, billing_period, price_xof from subscription_plan
                 where code = ? and active and billing_period <> 'TRIAL' for share
                """, (rs, i) -> new Plan(rs.getString("code"), rs.getString("name"),
                rs.getString("billing_period"), rs.getLong("price_xof"), rs.getObject("id", UUID.class)), planCode);
        if (plans.isEmpty()) throw new BusinessRuleException("Ce forfait payant n'est pas disponible.");
        List<CurrentSubscription> currentRows = jdbc.query("""
                select id, status, starts_at, ends_at from subscription
                 where organization_id = ? and status in ('TRIAL','ACTIVE')
                 order by starts_at desc, created_at desc limit 1 for update
                """, (rs, i) -> new CurrentSubscription(rs.getObject("id", UUID.class), rs.getString("status"),
                rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant()), organizationId);
        CurrentSubscription current = currentRows.isEmpty() ? null : currentRows.get(0);
        if (current != null && jdbc.queryForObject("select exists(select 1 from subscription_invoice where source_subscription_id = ? and status <> 'VOID')", Boolean.class, current.id())) {
            throw new BusinessRuleException("Une facture existe déjà pour la période à venir.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from subscription_invoice where organization_id = ? and status = 'DUE')", Boolean.class, organizationId))) {
            throw new BusinessRuleException("Une facture reste à régler pour cette association.");
        }

        Plan plan = plans.get(0);
        Instant startsAt = current != null && current.endsAt().isAfter(Instant.now()) ? current.endsAt() : Instant.now();
        return insertInvoice(organizationId, current == null ? null : current.id(), plan, startsAt, startsAt, actorId);
    }

    /** Le propriétaire n'appelle cette méthode qu'après avoir vérifié le paiement reçu hors application. */
    @Transactional
    public Invoice recordPayment(UUID invoiceId, String paymentReference, UUID actorId) {
        if (paymentReference == null || paymentReference.isBlank() || paymentReference.trim().length() > 200) {
            throw new BusinessRuleException("La référence du paiement est obligatoire (200 caractères maximum).");
        }
        List<Invoice> rows = jdbc.query(invoiceSelect() + " where i.id = ? for update of i",
                (rs, i) -> invoice(rs), invoiceId);
        if (rows.isEmpty()) throw new Exceptions.NotFoundException("Facture introuvable.");
        Invoice invoice = rows.get(0);
        if (!"DUE".equals(invoice.status())) throw new BusinessRuleException("Cette facture n'est plus à régler.");
        ensureNoUnresolvedWaveCheckout(invoiceId);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from organization where id = ? and status = 'ACTIVE')", Boolean.class, invoice.organizationId()))) {
            throw new BusinessRuleException("Cette association n'est pas active.");
        }

        Instant startsAt = invoice.periodStartsAt().isAfter(Instant.now()) ? invoice.periodStartsAt() : Instant.now();
        Instant endsAt = periodEnd(startsAt, invoice.billingPeriod());
        jdbc.update("""
                update subscription_invoice set status = 'PAID', payment_reference = ?, paid_at = now(),
                       recorded_by = ?, period_starts_at = ?, period_ends_at = ? where id = ? and status = 'DUE'
                """, paymentReference.trim(), actorId, Timestamp.from(startsAt), Timestamp.from(endsAt), invoiceId);
        jdbc.update("""
                insert into subscription(organization_id, plan_id, status, starts_at, ends_at)
                select organization_id, plan_id, 'ACTIVE', ?, ? from subscription_invoice where id = ?
                """, Timestamp.from(startsAt), Timestamp.from(endsAt), invoiceId);
        return invoicesForOrganization(invoice.organizationId()).stream().filter(i -> i.id().equals(invoiceId)).findFirst()
                .orElseThrow(() -> new Exceptions.NotFoundException("Facture introuvable après paiement."));
    }

    /** N'autorise une saisie manuelle qu'après confirmation que tout checkout Wave ouvert est réellement expiré. */
    private void ensureNoUnresolvedWaveCheckout(UUID invoiceId) {
        List<String> sessions = jdbc.query("""
                select wave_session_id from subscription_wave_checkout
                 where invoice_id = ? and status = 'OPEN' for update
                """, (rs, i) -> rs.getString(1), invoiceId);
        for (String sessionId : sessions) {
            if (!wave.enabled()) {
                throw new BusinessRuleException("Une session Wave est encore en cours. Réactivez temporairement Wave pour en vérifier l'état.");
            }
            WaveCheckoutClient.Session session = wave.retrieve(sessionId);
            if (!"expired".equals(session.checkoutStatus())) {
                throw new BusinessRuleException("Une session Wave peut encore être payée ou attend sa confirmation. Réessayez après son expiration.");
            }
            jdbc.update("update subscription_wave_checkout set status='EXPIRED', updated_at=now() where wave_session_id=? and status='OPEN'", sessionId);
        }
    }

    @Transactional
    public int expireSubscriptions() {
        return jdbc.update("update subscription set status = 'EXPIRED' where status in ('TRIAL','ACTIVE') and ends_at <= now()");
    }

    /** Génère les factures de renouvellement sept jours avant l'échéance des abonnements payants. */
    @Transactional
    public int issueUpcomingRenewalInvoices() {
        // ON CONFLICT handles concurrent instances; generated numbers are unique per row.
        return jdbc.update("""
                insert into subscription_invoice(organization_id, source_subscription_id, plan_id, invoice_number,
                    plan_code, plan_name, billing_period, amount_xof, due_at, period_starts_at, period_ends_at)
                select s.organization_id, s.id, p.id,
                       'MBA-' || upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 12)),
                       p.code, p.name, p.billing_period, p.price_xof, s.ends_at, s.ends_at,
                       s.ends_at + case p.billing_period when 'WEEKLY' then interval '1 week'
                         when 'MONTHLY' then interval '1 month' when 'QUARTERLY' then interval '3 months'
                         when 'YEARLY' then interval '1 year' end
                  from subscription s join subscription_plan p on p.id = s.plan_id
                 where s.status = 'ACTIVE' and s.starts_at <= now() and s.ends_at > now()
                   and s.ends_at <= now() + interval '7 days' and p.billing_period <> 'TRIAL'
                   and not exists (select 1 from subscription_invoice i where i.source_subscription_id = s.id and i.status <> 'VOID')
                   and not exists (select 1 from subscription_invoice i where i.organization_id = s.organization_id and i.status = 'DUE')
                on conflict do nothing
                """);
    }

    private Invoice insertInvoice(UUID organizationId, UUID sourceId, Plan plan, Instant dueAt, Instant startsAt, UUID actorId) {
        UUID id = jdbc.queryForObject("""
                insert into subscription_invoice(organization_id, source_subscription_id, plan_id, invoice_number,
                    plan_code, plan_name, billing_period, amount_xof, due_at, period_starts_at, period_ends_at, issued_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                returning id
                """, UUID.class, organizationId, sourceId, plan.id(), number(), plan.code(), plan.name(),
                plan.billingPeriod(), plan.priceXof(), Timestamp.from(dueAt), Timestamp.from(startsAt),
                Timestamp.from(periodEnd(startsAt, plan.billingPeriod())), actorId);
        return invoicesForOrganization(organizationId).stream().filter(i -> i.id().equals(id)).findFirst()
                .orElseThrow(() -> new Exceptions.NotFoundException("Facture introuvable après émission."));
    }

    private Instant periodEnd(Instant start, String period) {
        return jdbc.queryForObject("select (?::timestamptz + case ? when 'WEEKLY' then interval '1 week' when 'MONTHLY' then interval '1 month' when 'QUARTERLY' then interval '3 months' when 'YEARLY' then interval '1 year' end)",
                (rs, i) -> rs.getTimestamp(1).toInstant(), Timestamp.from(start), period);
    }

    private static String number() { return "MBA-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(); }

    private static String invoiceSelect() {
        return """
                select i.id, i.organization_id, o.name as organization_name, i.invoice_number, i.plan_code, i.plan_name,
                       i.billing_period, i.amount_xof, i.status, i.due_at, i.period_starts_at, i.period_ends_at,
                       i.payment_reference, i.issued_at, i.paid_at
                  from subscription_invoice i join organization o on o.id = i.organization_id
                """;
    }

    private static Invoice invoice(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("organization_name"), rs.getString("invoice_number"), rs.getString("plan_code"),
                rs.getString("plan_name"), rs.getString("billing_period"), rs.getLong("amount_xof"), rs.getString("status"),
                rs.getTimestamp("due_at").toInstant(), rs.getTimestamp("period_starts_at").toInstant(),
                rs.getTimestamp("period_ends_at").toInstant(), rs.getString("payment_reference"),
                rs.getTimestamp("issued_at").toInstant(), rs.getTimestamp("paid_at") == null ? null : rs.getTimestamp("paid_at").toInstant());
    }
}
