package sn.mbotaay.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Rapproche les événements Wave de façon idempotente ; seul un checkout réussi et correspondant au montant facture est crédité. */
@Service
public class WaveWebhookService {

    private static final Logger log = LoggerFactory.getLogger(WaveWebhookService.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    private record Attempt(UUID id, UUID invoiceId, UUID organizationId, String sessionId, long amountXof, String status) {}
    private record InvoiceRow(UUID organizationId, UUID planId, long amountXof, String status,
                              String billingPeriod, Instant periodStartsAt) {}

    public WaveWebhookService(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional
    public void accept(String body) {
        JsonNode event;
        try { event = json.readTree(body); }
        catch (Exception e) { throw new IllegalArgumentException("Événement Wave invalide."); }
        String eventId = text(event, "id");
        String eventType = text(event, "type");
        if (eventId == null || eventId.length() > 200 || eventType == null || eventType.length() > 100) {
            throw new IllegalArgumentException("Événement Wave incomplet.");
        }
        int inserted = jdbc.update("""
                insert into payment_webhook_event(provider,event_id,event_type)
                values ('WAVE',?,?) on conflict do nothing
                """, eventId, eventType);
        if (inserted == 0) return; // Wave renvoie un même événement tant qu'il n'a pas reçu un 2xx.

        JsonNode data = event.path("data");
        String sessionId = text(data, "id");
        String clientReference = text(data, "client_reference");
        if (!"checkout.session.completed".equals(eventType)) {
            finish(eventId, "IGNORED");
            return;
        }
        UUID referenceId = parseUuid(clientReference);
        List<Attempt> rows = jdbc.query("""
                select id, invoice_id, organization_id, wave_session_id, amount_xof, status
                  from subscription_wave_checkout
                 where wave_session_id = ? or id = ? for update
                """, (rs, i) -> new Attempt(rs.getObject("id", UUID.class), rs.getObject("invoice_id", UUID.class),
                rs.getObject("organization_id", UUID.class), rs.getString("wave_session_id"), rs.getLong("amount_xof"), rs.getString("status")),
                sessionId == null ? "" : sessionId, referenceId);
        if (rows.isEmpty()) {
            log.warn("Événement Wave {} sans checkout associé.", eventId);
            finish(eventId, "IGNORED");
            return;
        }
        Attempt attempt = rows.get(0);
        Long amount = parseLong(text(data, "amount"));
        String transactionId = text(data, "transaction_id");
        if (!attempt.id().toString().equals(clientReference)
                || !attempt.status().equals("OPEN")
                || !attempt.id().equals(referenceId)
                || sessionId == null || !sessionId.equals(attempt.sessionId())
                || !"complete".equals(text(data, "checkout_status"))
                || !"succeeded".equals(text(data, "payment_status"))
                || !"XOF".equals(text(data, "currency"))
                || amount == null || amount != attempt.amountXof()
                || transactionId == null || transactionId.isBlank()) {
            log.error("Événement Wave {} rejeté : statut, référence ou montant incohérent.", eventId);
            finish(eventId, "REJECTED");
            return;
        }

        String paymentReference = "WAVE:" + transactionId;
        List<InvoiceRow> invoiceRows = jdbc.query("""
                select organization_id, plan_id, amount_xof, status, billing_period, period_starts_at
                  from subscription_invoice where id = ? for update
                """, (rs, i) -> new InvoiceRow(rs.getObject("organization_id", UUID.class),
                rs.getObject("plan_id", UUID.class), rs.getLong("amount_xof"), rs.getString("status"),
                rs.getString("billing_period"), rs.getTimestamp("period_starts_at").toInstant()), attempt.invoiceId());
        if (invoiceRows.isEmpty() || !invoiceRows.get(0).organizationId().equals(attempt.organizationId())
                || invoiceRows.get(0).amountXof() != amount) {
            log.error("Checkout Wave {} ne correspond pas à une facture valide.", sessionId);
            finish(eventId, "REJECTED");
            return;
        }
        InvoiceRow invoice = invoiceRows.get(0);
        if (!"DUE".equals(invoice.status())) {
            jdbc.update("update subscription_wave_checkout set status='DUPLICATE_PAYMENT', transaction_id=?, updated_at=now() where id=?",
                    transactionId, attempt.id());
            log.error("Paiement Wave en double pour la facture {}; examen manuel requis.", attempt.invoiceId());
            finish(eventId, "DUPLICATE_PAYMENT");
            return;
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from subscription_invoice where lower(payment_reference)=lower(?))",
                Boolean.class, paymentReference))) {
            finish(eventId, "REJECTED");
            return;
        }

        Instant startsAt = invoice.periodStartsAt().isAfter(Instant.now()) ? invoice.periodStartsAt() : Instant.now();
        Instant endsAt = jdbc.queryForObject("""
                select (?::timestamptz + case ? when 'WEEKLY' then interval '1 week'
                    when 'MONTHLY' then interval '1 month' when 'QUARTERLY' then interval '3 months'
                    when 'YEARLY' then interval '1 year' end)
                """, (rs, i) -> rs.getTimestamp(1).toInstant(), Timestamp.from(startsAt), invoice.billingPeriod());
        jdbc.update("""
                update subscription_invoice set status='PAID', payment_reference=?, paid_at=now(),
                    period_starts_at=?, period_ends_at=? where id=? and status='DUE'
                """, paymentReference, Timestamp.from(startsAt), Timestamp.from(endsAt), attempt.invoiceId());
        jdbc.update("""
                insert into subscription(organization_id,plan_id,status,starts_at,ends_at)
                values (?,?,'ACTIVE',?,?)
                """, attempt.organizationId(), invoice.planId(), Timestamp.from(startsAt), Timestamp.from(endsAt));
        jdbc.update("update subscription_wave_checkout set status='PAID', transaction_id=?, updated_at=now() where id=?",
                transactionId, attempt.id());
        finish(eventId, "PROCESSED");
    }

    private void finish(String eventId, String outcome) {
        jdbc.update("update payment_webhook_event set outcome=?, processed_at=now() where provider='WAVE' and event_id=?",
                outcome, eventId);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static UUID parseUuid(String value) {
        try { return value == null ? null : UUID.fromString(value); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static Long parseLong(String value) {
        try { return value == null ? null : Long.valueOf(value); }
        catch (NumberFormatException e) { return null; }
    }
}
