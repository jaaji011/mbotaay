package sn.mbotaay.web;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.RolePermissionService;

@RestController
@RequestMapping("/api/v1/role-permissions")
@PreAuthorize("hasAuthority('USER_MANAGE')")
public class RolePermissionController {
    private final RolePermissionService service;
    public RolePermissionController(RolePermissionService service){this.service=service;}
    @GetMapping public List<RolePermissionService.Config> list(@AuthenticationPrincipal AuthPrincipal actor){return service.list(actor);}
    @PostMapping public List<RolePermissionService.Config> save(@RequestBody List<RolePermissionService.Config> configs,
                                                                @AuthenticationPrincipal AuthPrincipal actor){return service.save(configs,actor);}
}
