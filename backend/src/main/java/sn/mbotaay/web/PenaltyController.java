package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.PenaltyService;
import sn.mbotaay.service.PenaltyService.PenaltyView;
import sn.mbotaay.service.PenaltyService.RunResult;
import sn.mbotaay.service.PenaltyPaymentService;
import sn.mbotaay.service.PenaltyPaymentService.PaymentView;
import sn.mbotaay.service.PenaltyExemptionService;
import sn.mbotaay.service.PenaltyExemptionService.ExemptionView;

/** Pénalités de retard : consultation, recalcul, validation et exonération motivée. */
@RestController
@RequestMapping("/api/v1/penalties")
public class PenaltyController {

    public record ValidateRequest(@NotNull Long amountXof) {}

    public record ReasonRequest(@NotNull @Size(min = 5, max = 500) String reason) {}
    public record RecordPaymentRequest(@NotNull Long amountXof, @NotNull PaymentMethod method, @Size(max = 160) String providerRef) {}
    public record ConfirmPaymentRequest(@NotNull @Size(min = 1, max = 160) String providerRef) {}
    public record PartialExemptionRequest(@NotNull @Positive Long amountXof,@NotNull @Size(min=5,max=500) String reason) {}

    private final PenaltyService service;
    private final PenaltyPaymentService paymentService;
    private final PenaltyExemptionService exemptionService;

    public PenaltyController(PenaltyService service, PenaltyPaymentService paymentService,PenaltyExemptionService exemptionService) {
        this.service = service;
        this.paymentService = paymentService;
        this.exemptionService=exemptionService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PENALTY_MANAGE','PENALTY_VALIDATE')")
    public List<PenaltyView> list(@RequestParam(required = false) PenaltyStatus status) {
        return service.list(status);
    }

    /** Lance le calcul tout de suite (en plus de la tâche de nuit) pour l'association de la personne connectée. */
    @PostMapping("/recalculate")
    @PreAuthorize("hasAuthority('PENALTY_MANAGE')")
    public RunResult recalculate(@AuthenticationPrincipal AuthPrincipal actor) {
        return service.computeForCurrentTenant(LocalDate.now(ZoneId.of("Africa/Dakar")), actor);
    }

    @PostMapping("/{id}/validate")
    @PreAuthorize("hasAuthority('PENALTY_VALIDATE')")
    public PenaltyView validate(@PathVariable UUID id, @Valid @RequestBody ValidateRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.validate(id, req.amountXof(), actor);
    }

    @PostMapping("/{id}/exemption")
    @PreAuthorize("hasAuthority('PENALTY_MANAGE')")
    public PenaltyView requestExemption(@PathVariable UUID id, @Valid @RequestBody ReasonRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.requestExemption(id, req.reason(), actor);
    }

    @PostMapping("/{id}/exemption/approve")
    @PreAuthorize("hasAuthority('PENALTY_VALIDATE')")
    public PenaltyView approveExemption(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.approveExemption(id, actor);
    }

    @PostMapping("/{id}/exemption/reject")
    @PreAuthorize("hasAuthority('PENALTY_VALIDATE')")
    public PenaltyView rejectExemption(@PathVariable UUID id, @Valid @RequestBody ReasonRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.rejectExemption(id, req.reason(), actor);
    }

    @GetMapping("/{id}/partial-exemptions")
    @PreAuthorize("hasAnyAuthority('PENALTY_MANAGE','PENALTY_VALIDATE')")
    public List<ExemptionView> partialExemptions(@PathVariable UUID id){return exemptionService.list(id);}

    @PostMapping("/{id}/partial-exemptions")
    @PreAuthorize("hasAuthority('PENALTY_MANAGE')")
    public ExemptionView requestPartialExemption(@PathVariable UUID id,@Valid @RequestBody PartialExemptionRequest req,@AuthenticationPrincipal AuthPrincipal actor){
        return exemptionService.request(id,req.amountXof(),req.reason(),actor);
    }

    @PostMapping("/partial-exemptions/{exemptionId}/approve")
    @PreAuthorize("hasAuthority('PENALTY_VALIDATE')")
    public ExemptionView approvePartialExemption(@PathVariable UUID exemptionId,@AuthenticationPrincipal AuthPrincipal actor){return exemptionService.approve(exemptionId,actor);}

    @PostMapping("/partial-exemptions/{exemptionId}/reject")
    @PreAuthorize("hasAuthority('PENALTY_VALIDATE')")
    public ExemptionView rejectPartialExemption(@PathVariable UUID exemptionId,@Valid @RequestBody ReasonRequest req,@AuthenticationPrincipal AuthPrincipal actor){
        return exemptionService.reject(exemptionId,req.reason(),actor);
    }

    @GetMapping("/{id}/payments")
    @PreAuthorize("hasAnyAuthority('PENALTY_MANAGE','PENALTY_VALIDATE')")
    public List<PaymentView> payments(@PathVariable UUID id) { return paymentService.list(id); }

    @PostMapping("/{id}/payments")
    @PreAuthorize("hasAuthority('PENALTY_MANAGE')")
    public PaymentView recordPayment(@PathVariable UUID id, @Valid @RequestBody RecordPaymentRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return paymentService.record(id, req.amountXof(), req.method(), req.providerRef(), actor);
    }

    @PostMapping("/payments/{paymentId}/confirm")
    @PreAuthorize("hasAuthority('PAYMENT_CONFIRM')")
    public PaymentView confirmPayment(@PathVariable UUID paymentId, @Valid @RequestBody ConfirmPaymentRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return paymentService.confirm(paymentId, req.providerRef(), actor);
    }

    @PostMapping("/payments/{paymentId}/reverse")
    @PreAuthorize("hasAuthority('PAYMENT_REVERSE')")
    public PaymentView reversePayment(@PathVariable UUID paymentId, @Valid @RequestBody ReasonRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return paymentService.reverse(paymentId, req.reason(), actor);
    }
}
