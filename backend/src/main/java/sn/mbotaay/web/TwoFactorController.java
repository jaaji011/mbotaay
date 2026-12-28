package sn.mbotaay.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.AuthThrottle;
import sn.mbotaay.service.TwoFactorService;
import sn.mbotaay.web.Dtos.AuthResponse;
import sn.mbotaay.web.UserDtos.TwoFactorCodeRequest;
import sn.mbotaay.web.UserDtos.TwoFactorDisableRequest;
import sn.mbotaay.web.UserDtos.TwoFactorEnabledResponse;
import sn.mbotaay.web.UserDtos.TwoFactorSetupResponse;
import sn.mbotaay.web.UserDtos.TwoFactorStatus;

/** Double authentification de SON propre compte (refusée au jeton « mot de passe provisoire »). */
@RestController
@RequestMapping("/api/v1/account/2fa")
@PreAuthorize("hasAuthority('SECURITY_SELF')")
public class TwoFactorController {

    private final TwoFactorService service;
    private final AuthThrottle throttle;

    public TwoFactorController(TwoFactorService service, AuthThrottle throttle) {
        this.service = service;
        this.throttle = throttle;
    }

    @GetMapping
    public TwoFactorStatus status(@AuthenticationPrincipal AuthPrincipal actor) {
        var s = service.status(actor);
        return new TwoFactorStatus(s.enabled(), s.recoveryCodesLeft());
    }

    @PostMapping("/setup")
    public TwoFactorSetupResponse setup(@AuthenticationPrincipal AuthPrincipal actor) {
        var s = service.setup(actor);
        return new TwoFactorSetupResponse(s.secret(), s.otpauthUri());
    }

    @PostMapping("/enable")
    public TwoFactorEnabledResponse enable(@Valid @RequestBody TwoFactorCodeRequest req, @AuthenticationPrincipal AuthPrincipal actor,
                                           HttpServletRequest http) {
        var e = service.enable(actor, req.code(), throttle.ip(http));
        return new TwoFactorEnabledResponse(e.recoveryCodes(), e.session());
    }

    @PostMapping("/disable")
    public AuthResponse disable(@Valid @RequestBody TwoFactorDisableRequest req, @AuthenticationPrincipal AuthPrincipal actor,
                                HttpServletRequest http) {
        return service.disable(actor, req.password(), req.code(), throttle.ip(http));
    }
}
