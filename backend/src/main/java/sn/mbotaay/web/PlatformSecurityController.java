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
import sn.mbotaay.service.PlatformSecurityService;
import sn.mbotaay.service.PlatformSecurityService.Block;

/** Propriétaire de la plateforme : tous les blocages en cours (comptes ET adresses IP) et leur levée. */
@RestController
@RequestMapping("/api/v1/platform/security/blocks")
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class PlatformSecurityController {

    public record UnblockRequest(@NotBlank String bucket, @NotBlank String key) {}

    private final PlatformSecurityService service;

    public PlatformSecurityController(PlatformSecurityService service) {
        this.service = service;
    }

    @GetMapping
    public List<Block> list() {
        return service.list();
    }

    @PostMapping("/unblock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@Valid @RequestBody UnblockRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        service.unblock(actor, req.bucket(), req.key());
    }
}
