package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.SubscriptionBillingService;
import sn.mbotaay.service.SubscriptionBillingService.Invoice;

/** Émission d'une facture et enregistrement d'un paiement vérifié hors application. */
@RestController
@RequestMapping("/api/v1/platform/billing")
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class PlatformBillingController {

    public record IssueInvoiceRequest(@NotBlank @Size(max = 30) String planCode) {}
    public record RecordPaymentRequest(@NotBlank @Size(max = 200) String paymentReference) {}

    private final SubscriptionBillingService billing;

    public PlatformBillingController(SubscriptionBillingService billing) { this.billing = billing; }

    @GetMapping("/invoices")
    public List<Invoice> invoices() { return billing.recentInvoices(); }

    @PostMapping("/organizations/{organizationId}/invoices")
    public Invoice issue(@PathVariable UUID organizationId, @Valid @RequestBody IssueInvoiceRequest request,
                         @AuthenticationPrincipal AuthPrincipal actor) {
        return billing.issue(organizationId, request.planCode(), actor.userId());
    }

    @PostMapping("/invoices/{invoiceId}/payment")
    public Invoice recordPayment(@PathVariable UUID invoiceId, @Valid @RequestBody RecordPaymentRequest request,
                                 @AuthenticationPrincipal AuthPrincipal actor) {
        return billing.recordPayment(invoiceId, request.paymentReference(), actor.userId());
    }
}
