package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.SubscriptionBillingService;
import sn.mbotaay.service.SubscriptionBillingService.Invoice;
import sn.mbotaay.service.SubscriptionBillingService.PlanOption;
import sn.mbotaay.service.SubscriptionAccessService;
import sn.mbotaay.service.WaveSubscriptionCheckoutService;
import sn.mbotaay.service.WaveSubscriptionCheckoutService.Checkout;

/** Consultation de la facturation et demande de facture par l'administratrice de l'association. */
@RestController
@RequestMapping("/api/v1/billing")
public class SubscriptionBillingController {

    public record IssueInvoiceRequest(@NotBlank @Size(max = 30) String planCode) {}
    public record BillingResponse(boolean subscriptionActive, List<PlanOption> plans, List<Invoice> invoices,
                                  boolean wavePaymentEnabled) {}

    private final SubscriptionBillingService billing;
    private final SubscriptionAccessService access;
    private final WaveSubscriptionCheckoutService wave;

    public SubscriptionBillingController(SubscriptionBillingService billing, SubscriptionAccessService access,
                                         WaveSubscriptionCheckoutService wave) {
        this.billing = billing;
        this.access = access;
        this.wave = wave;
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('ORG_SETTINGS')")
    public BillingResponse invoices(@AuthenticationPrincipal AuthPrincipal actor) {
        return new BillingResponse(access.hasActivePeriod(actor.organizationId()), billing.plans(),
                billing.invoicesForOrganization(actor.organizationId()), wave.enabled());
    }

    @PostMapping("/invoices")
    @PreAuthorize("hasAuthority('ORG_SETTINGS')")
    public Invoice issue(@Valid @RequestBody IssueInvoiceRequest request,
                         @AuthenticationPrincipal AuthPrincipal actor) {
        return billing.issue(actor.organizationId(), request.planCode(), actor.userId());
    }

    @PostMapping("/invoices/{invoiceId}/wave-checkout")
    @PreAuthorize("hasAuthority('ORG_SETTINGS')")
    public Checkout waveCheckout(@PathVariable UUID invoiceId, @AuthenticationPrincipal AuthPrincipal actor) {
        return wave.create(actor.organizationId(), invoiceId);
    }
}
