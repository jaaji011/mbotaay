package sn.mbotaay.web;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.domain.Enums.LedgerAccount;
import sn.mbotaay.service.PayoutService;
import sn.mbotaay.service.PayoutService.PayoutView;
import sn.mbotaay.security.PermissionResolver;
import sn.mbotaay.web.PayoutDtos.PayoutReasonRequest;
import sn.mbotaay.web.PayoutDtos.PayoutResponse;
import sn.mbotaay.web.PayoutDtos.RotationResponse;
import sn.mbotaay.web.PayoutDtos.SetRotationRequest;

/** Ordre de passage et distributions (tours de bénéficiaires). */
@RestController
@RequestMapping("/api/v1/tontines")
public class PayoutController {

    private final PayoutService service;
    private final PermissionResolver permissions;

    public PayoutController(PayoutService service, PermissionResolver permissions) {
        this.service = service;
        this.permissions = permissions;
    }

    private PayoutResponse response(PayoutView view, AuthPrincipal actor) {
        return PayoutResponse.from(view, actor, permissions.resolve(actor.userId(),actor.organizationId(),actor.role()));
    }

    // ---- ordre de passage

    @GetMapping("/{id}/rotation")
    @PreAuthorize("hasAuthority('TONTINE_READ')")
    public RotationResponse rotation(@PathVariable UUID id) {
        return RotationResponse.from(service.rotation(id));
    }

    /** Ordre manuel : liste complète des membres dans l'ordre voulu. */
    @PutMapping("/{id}/rotation")
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public RotationResponse setRotation(@PathVariable UUID id, @Valid @RequestBody SetRotationRequest req,
                                        @AuthenticationPrincipal AuthPrincipal actor) {
        return RotationResponse.from(service.setRotation(id, req.memberIds(), actor));
    }

    /** Ordre automatique : tirage au sort. */
    @PostMapping("/{id}/rotation/draw")
    @PreAuthorize("hasAuthority('TONTINE_WRITE')")
    public RotationResponse draw(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return RotationResponse.from(service.drawRotation(id, actor));
    }

    // ---- distributions

    @GetMapping("/{id}/payouts")
    @PreAuthorize("hasAuthority('TONTINE_READ')")
    public List<PayoutResponse> list(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.list(id).stream().map(v -> response(v, actor)).toList();
    }

    @PostMapping("/{id}/payouts/plan")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYOUT_MANAGE')")
    public List<PayoutResponse> plan(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.plan(id, actor).stream().map(v -> response(v, actor)).toList();
    }

    @PostMapping("/payouts/{payoutId}/submit")
    @PreAuthorize("hasAuthority('PAYOUT_MANAGE')")
    public PayoutResponse submit(@PathVariable UUID payoutId, @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.submit(payoutId, actor), actor);
    }

    @PostMapping("/payouts/{payoutId}/validate")
    @PreAuthorize("hasAuthority('PAYOUT_VALIDATE')")
    public PayoutResponse validate(@PathVariable UUID payoutId, @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.validate(payoutId, actor), actor);
    }

    @PostMapping("/payouts/{payoutId}/pay")
    @PreAuthorize("hasAuthority('PAYOUT_MANAGE')")
    public PayoutResponse pay(@PathVariable UUID payoutId,@RequestParam(defaultValue="CASH") LedgerAccount accountType,@AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.pay(payoutId, accountType, actor), actor);
    }

    @PostMapping("/payouts/{payoutId}/cancel")
    @PreAuthorize("hasAuthority('PAYOUT_MANAGE')")
    public PayoutResponse cancel(@PathVariable UUID payoutId, @Valid @RequestBody PayoutReasonRequest req,
                                 @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.cancel(payoutId, req.reason(), actor), actor);
    }

    @PostMapping("/payouts/{payoutId}/reverse")
    @PreAuthorize("hasAuthority('PAYOUT_VALIDATE')")
    public PayoutResponse reverse(@PathVariable UUID payoutId, @Valid @RequestBody PayoutReasonRequest req,
                                  @AuthenticationPrincipal AuthPrincipal actor) {
        return response(service.reverse(payoutId, req.reason(), actor), actor);
    }
}
