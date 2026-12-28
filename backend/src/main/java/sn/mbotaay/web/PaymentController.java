package sn.mbotaay.web;

import jakarta.validation.Valid;
import java.util.UUID;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import sn.mbotaay.domain.Enums.ConfirmationSource;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.PaymentService;
import sn.mbotaay.service.PaymentReceiptService;
import sn.mbotaay.web.Dtos.PaymentResponse;
import sn.mbotaay.web.Dtos.ReconcilePaymentRequest;
import sn.mbotaay.web.Dtos.RecordPaymentRequest;
import sn.mbotaay.web.Dtos.ReversePaymentRequest;
import sn.mbotaay.web.Dtos.PaymentPreviewRequest;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService service;
    private final PaymentReceiptService receipts;

    public PaymentController(PaymentService service, PaymentReceiptService receipts) {
        this.service = service;
        this.receipts = receipts;
    }

    @GetMapping(value = "/{id}/receipt.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('PAYMENT_RECORD','PAYMENT_CONFIRM','LEDGER_READ','SELF_READ')")
    public ResponseEntity<byte[]> receipt(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        byte[] pdf = receipts.create(id, actor);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recu-cotisation-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAuthority('PAYMENT_CONFIRM')")
    public List<PaymentResponse> pending() {
        return service.pendingReconciliation().stream().map(p -> PaymentResponse.from(p, java.util.List.of(),0)).toList();
    }

    @GetMapping("/options")
    @PreAuthorize("hasAuthority('PAYMENT_RECORD')")
    public List<PaymentService.PaymentOption> options(@RequestParam UUID tontineId) { return service.options(tontineId); }

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('PAYMENT_RECORD')")
    public PaymentService.PaymentPreview preview(@Valid @RequestBody PaymentPreviewRequest req) {
        return service.preview(req.installmentId(),req.amountXof());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYMENT_RECORD')")
    public PaymentResponse record(@Valid @RequestBody RecordPaymentRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return respond(service.record(req.installmentId(), req.amountXof(), req.method(), req.providerRef(), req.note(), actor));
    }

    /** Rapprochement avec le relevé de l'opérateur. (Le futur webhook signé appellera confirmFromOperator directement.) */
    @PostMapping("/{id}/reconcile")
    @PreAuthorize("hasAuthority('PAYMENT_CONFIRM')")
    public PaymentResponse reconcile(@PathVariable UUID id, @Valid @RequestBody ReconcilePaymentRequest req,
                                     @AuthenticationPrincipal AuthPrincipal actor) {
        return respond(service.confirmFromOperator(id, req.providerRef(), ConfirmationSource.RECONCILIATION, actor));
    }

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('PAYMENT_REVERSE')")
    public PaymentResponse reverse(@PathVariable UUID id, @Valid @RequestBody ReversePaymentRequest req,
                                   @AuthenticationPrincipal AuthPrincipal actor) {
        return respond(service.reverse(id, req.reason(), actor));
    }

    private PaymentResponse respond(sn.mbotaay.domain.Payment p) {
        return PaymentResponse.from(p, service.allocationsOf(p.getId()),service.unappliedCreditOf(p));
    }
}
