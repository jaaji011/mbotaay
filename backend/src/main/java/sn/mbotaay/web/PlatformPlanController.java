package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.PlatformPlanService;
import sn.mbotaay.service.PlatformPlanService.Plan;
import sn.mbotaay.service.PlatformPlanService.Update;

/** Gestion du catalogue des forfaits, réservée au propriétaire de la plateforme. */
@RestController
@RequestMapping("/api/v1/platform/plans")
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class PlatformPlanController {

    public record UpdateRequest(@NotBlank @Size(max = 100) String name,
                                @NotNull @Min(0) Long priceXof,
                                @PositiveOrZero Integer maxMembers,
                                @PositiveOrZero Integer maxTontines,
                                @NotNull Boolean active) {}

    private final PlatformPlanService service;

    public PlatformPlanController(PlatformPlanService service) {
        this.service = service;
    }

    @GetMapping
    public List<Plan> list() {
        return service.list();
    }

    @PutMapping("/{id}")
    public Plan update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request,
                       @AuthenticationPrincipal AuthPrincipal actor) {
        return service.update(id, new Update(request.name(), request.priceXof(), request.maxMembers(),
                request.maxTontines(), request.active()), actor.userId());
    }
}
