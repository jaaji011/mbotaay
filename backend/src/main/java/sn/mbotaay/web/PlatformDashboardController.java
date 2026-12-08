package sn.mbotaay.web;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.service.PlatformDashboardService;
import sn.mbotaay.service.PlatformDashboardService.OrganizationSubscription;
import sn.mbotaay.service.PlatformDashboardService.Summary;

/** Tableau de bord du propriétaire : état des organisations et abonnements, sans données financières. */
@RestController
@RequestMapping("/api/v1/platform/dashboard")
@PreAuthorize("hasAuthority('PLATFORM_MANAGE')")
public class PlatformDashboardController {

    public record DashboardResponse(Summary summary, List<OrganizationSubscription> recentOrganizations) {}

    private final PlatformDashboardService service;

    public PlatformDashboardController(PlatformDashboardService service) {
        this.service = service;
    }

    @GetMapping
    public DashboardResponse dashboard() {
        return new DashboardResponse(service.summary(), service.recentOrganizations());
    }
}
