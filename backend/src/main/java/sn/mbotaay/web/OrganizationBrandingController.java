package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.OrganizationBrandingService;
import sn.mbotaay.service.OrganizationBrandingService.Branding;

@RestController
@RequestMapping("/api/v1/organization/branding")
public class OrganizationBrandingController {
    public record ColorRequest(@NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "La couleur doit être un code hexadécimal #RRGGBB.") String primaryColor) {}

    private final OrganizationBrandingService service;

    public OrganizationBrandingController(OrganizationBrandingService service) {
        this.service = service;
    }

    @GetMapping
    public Branding get(@AuthenticationPrincipal AuthPrincipal actor) {
        return service.get(actor.organizationId());
    }

    @PutMapping
    @PreAuthorize("hasAuthority('ORG_SETTINGS')")
    public Branding update(@Valid @RequestBody ColorRequest request, @AuthenticationPrincipal AuthPrincipal actor) {
        return service.updateColor(actor.organizationId(), request.primaryColor());
    }
}
