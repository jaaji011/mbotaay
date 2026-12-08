package sn.mbotaay.web;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.PermissionResolver;
import sn.mbotaay.service.MySpaceService;
import sn.mbotaay.service.MemberNotificationService;
import sn.mbotaay.service.MemberAttestationService;
import sn.mbotaay.service.MemberNotificationPreferenceService;
import sn.mbotaay.web.MeDtos.MySpaceResponse;
import sn.mbotaay.web.MeDtos.NotificationPreferences;
import sn.mbotaay.web.MeDtos.UpdateNotificationPreferences;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final MySpaceService service;
    private final PermissionResolver permissions;
    private final MemberNotificationService notifications;
    private final MemberAttestationService attestations;
    private final MemberNotificationPreferenceService notificationPreferences;

    public MeController(MySpaceService service, PermissionResolver permissions,MemberNotificationService notifications,
                        MemberAttestationService attestations, MemberNotificationPreferenceService notificationPreferences) {
        this.service = service;
        this.permissions = permissions;
        this.notifications=notifications;
        this.attestations=attestations;
        this.notificationPreferences=notificationPreferences;
    }

    @GetMapping("/space")
    @PreAuthorize("hasAuthority('SELF_READ')")
    public MySpaceResponse space(@AuthenticationPrincipal AuthPrincipal actor) {
        return service.space(actor);
    }

    @GetMapping("/notification-preferences")
    @PreAuthorize("hasAuthority('SELF_READ')")
    public NotificationPreferences notificationPreferences(@AuthenticationPrincipal AuthPrincipal actor) {
        return notificationPreferences.get(actor);
    }

    @PutMapping("/notification-preferences")
    @PreAuthorize("hasAuthority('SELF_READ')")
    public NotificationPreferences updateNotificationPreferences(@Valid @RequestBody UpdateNotificationPreferences request,
                                                                   @AuthenticationPrincipal AuthPrincipal actor) {
        return notificationPreferences.update(request, actor);
    }

    @GetMapping(value = "/attestation.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('SELF_READ')")
    public ResponseEntity<byte[]> attestation(@RequestParam java.util.UUID tontineId, @AuthenticationPrincipal AuthPrincipal actor) {
        byte[] pdf = attestations.create(tontineId, actor);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=attestation-cotisations.pdf")
                .contentType(MediaType.APPLICATION_PDF).contentLength(pdf.length).body(pdf);
    }

    @GetMapping("/permissions")
    public java.util.Set<sn.mbotaay.security.Permission> permissions(@AuthenticationPrincipal AuthPrincipal actor) {
        return permissions.resolve(actor.userId(), actor.organizationId(), actor.role());
    }

    @GetMapping("/notifications")
    @PreAuthorize("hasAuthority('SELF_READ')")
    public java.util.List<sn.mbotaay.web.MeDtos.NotificationView> notifications(@AuthenticationPrincipal AuthPrincipal actor){return notifications.unread(actor);}

    @PostMapping("/notifications/{id}/read")
    @PreAuthorize("hasAuthority('SELF_READ')")
    public void readNotification(@PathVariable java.util.UUID id,@AuthenticationPrincipal AuthPrincipal actor){notifications.markRead(id,actor);}
}
