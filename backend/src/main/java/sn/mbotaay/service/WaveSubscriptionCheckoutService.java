package sn.mbotaay.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;

/** Crée un checkout Wave pour une facture d'abonnement impayée. */
@Service
public class WaveSubscriptionCheckoutService {

    public record Checkout(UUID invoiceId, String launchUrl, Instant expiresAt) {}
    private record InvoiceRow(long amountXof, String status) {}
    private record OpenCheckout(UUID id, String sessionId, String launchUrl, Instant expiresAt) {}

    private final JdbcTemplate jdbc;
    private final WaveCheckoutClient wave;

    public WaveSubscriptionCheckoutService(JdbcTemplate jdbc, WaveCheckoutClient wave) {
        this.jdbc = jdbc;
        this.wave = wave;
    }

    public boolean enabled() { return wave.enabled(); }

    @Transactional
    public Checkout create(UUID organizationId, UUID invoiceId) {
        List<InvoiceRow> invoices = jdbc.query("""
                select amount_xof, status from subscription_invoice
                 where organization_id = ? and id = ? for update
                """, (rs, i) -> new InvoiceRow(rs.getLong("amount_xof"), rs.getString("status")),
                organizationId, invoiceId);
        if (invoices.isEmpty()) throw new NotFoundException("Facture introuvable.");
        InvoiceRow invoice = invoices.get(0);
        if (!"DUE".equals(invoice.status())) throw new BusinessRuleException("Cette facture n'est plus à régler.");
        if (invoice.amountXof() < 1) throw new BusinessRuleException("Cette facture ne peut pas être réglée par Wave.");

        List<OpenCheckout> open = jdbc.query("""
                select id, wave_session_id, launch_url, expires_at from subscription_wave_checkout
                 where invoice_id = ? and status = 'OPEN' for update
                """, (rs, i) -> new OpenCheckout(rs.getObject("id", UUID.class), rs.getString("wave_session_id"),
                rs.getString("launch_url"), rs.getTimestamp("expires_at").toInstant()), invoiceId);
        if (!open.isEmpty()) {
            OpenCheckout current = open.get(0);
            if (current.expiresAt().isAfter(Instant.now())) {
                return new Checkout(invoiceId, current.launchUrl(), current.expiresAt());
            }
            WaveCheckoutClient.Session remote = wave.retrieve(current.sessionId());
            if ("complete".equals(remote.checkoutStatus()) && "succeeded".equals(remote.paymentStatus())) {
                throw new BusinessRuleException("Le paiement Wave est reçu et sa confirmation est en cours.");
            }
            if (!"expired".equals(remote.checkoutStatus())) {
                jdbc.update("update subscription_wave_checkout set expires_at = ?, updated_at = now() where id = ?",
                        Timestamp.from(remote.expiresAt()), current.id());
                return new Checkout(invoiceId, remote.launchUrl(), remote.expiresAt());
            }
            jdbc.update("update subscription_wave_checkout set status = 'EXPIRED', updated_at = now() where id = ?",
                    current.id());
        }

        UUID checkoutId = UUID.randomUUID();
        WaveCheckoutClient.Session session = wave.create(invoice.amountXof(), checkoutId.toString());
        jdbc.update("""
                insert into subscription_wave_checkout(id, organization_id, invoice_id, wave_session_id,
                    launch_url, amount_xof, status, expires_at)
                values (?, ?, ?, ?, ?, ?, 'OPEN', ?)
                """, checkoutId, organizationId, invoiceId, session.id(), session.launchUrl(), invoice.amountXof(),
                Timestamp.from(session.expiresAt()));
        return new Checkout(invoiceId, session.launchUrl(), session.expiresAt());
    }
}
