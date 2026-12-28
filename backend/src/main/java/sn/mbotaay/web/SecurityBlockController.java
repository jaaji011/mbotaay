package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.SecurityBlockService;
import sn.mbotaay.service.SecurityBlockService.Block;

/** Comptes de l'association temporairement bloqués après trop de tentatives, et levée du blocage. */
@RestController
@RequestMapping("/api/v1/security/blocks")
public class SecurityBlockController {

    public record UnblockRequest(@NotBlank String kind, @NotBlank String key) {}

    private final SecurityBlockService service;

    public SecurityBlockController(SecurityBlockService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public List<Block> list(@AuthenticationPrincipal AuthPrincipal actor) {
        return service.list(actor);
    }

    @PostMapping("/unblock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public void unblock(@Valid @RequestBody UnblockRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        service.unblock(actor, req.kind(), req.key());
    }
}
