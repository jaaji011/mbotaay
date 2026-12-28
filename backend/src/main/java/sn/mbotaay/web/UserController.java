package sn.mbotaay.web;

import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.UserService;
import sn.mbotaay.web.Dtos.AuthResponse;
import sn.mbotaay.web.UserDtos.ChangePasswordRequest;
import sn.mbotaay.web.UserDtos.AccountProfileRequest;
import sn.mbotaay.web.UserDtos.AccountProfileResponse;
import sn.mbotaay.web.UserDtos.ChangeUserRoleRequest;
import sn.mbotaay.web.UserDtos.ChangeUserStatusRequest;
import sn.mbotaay.web.UserDtos.CreateUserRequest;
import sn.mbotaay.web.UserDtos.CredentialsResponse;
import sn.mbotaay.web.UserDtos.UserOptions;
import sn.mbotaay.web.UserDtos.UserResponse;

@RestController
@RequestMapping("/api/v1")
public class UserController {

    private final UserService service;
    private final RefreshCookieService refreshCookie;

    public UserController(UserService service, RefreshCookieService refreshCookie) {
        this.service = service;
        this.refreshCookie = refreshCookie;
    }

    @GetMapping("/account/profile")
    public AccountProfileResponse accountProfile(@AuthenticationPrincipal AuthPrincipal actor) {
        return new AccountProfileResponse(service.accountSex(actor));
    }

    @org.springframework.web.bind.annotation.PutMapping("/account/profile")
    public AccountProfileResponse updateAccountProfile(@Valid @RequestBody AccountProfileRequest req,
                                                        @AuthenticationPrincipal AuthPrincipal actor) {
        return new AccountProfileResponse(service.updateAccountSex(req.sex(), actor));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public List<UserResponse> list() {
        return service.list().stream().map(UserResponse::from).toList();
    }

    @GetMapping("/users/options")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserOptions options() {
        return new UserOptions(service.emailEnabled());
    }

    /** Invite un utilisateur : renvoie son mot de passe provisoire, une seule fois. */
    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public CredentialsResponse create(@Valid @RequestBody CreateUserRequest req, @AuthenticationPrincipal AuthPrincipal actor) {
        return CredentialsResponse.from(service.create(req.fullName(), req.phone(), req.email(), req.role(), req.memberId(), req.sendEmail(), actor));
    }

    @PostMapping("/users/{id}/role")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse changeRole(@PathVariable UUID id, @Valid @RequestBody ChangeUserRoleRequest req,
                                   @AuthenticationPrincipal AuthPrincipal actor) {
        return UserResponse.from(service.changeRole(id, req.role(), actor));
    }

    @org.springframework.web.bind.annotation.PutMapping("/users/{id}/invitation")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse editInvitation(@PathVariable UUID id, @Valid @RequestBody UserDtos.EditInvitationRequest req,
                                       @AuthenticationPrincipal AuthPrincipal actor) {
        return UserResponse.from(service.editInvitation(id, req.fullName(), req.email(), req.phone(), actor));
    }

    @PostMapping("/users/{id}/status")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeUserStatusRequest req,
                                     @AuthenticationPrincipal AuthPrincipal actor) {
        return UserResponse.from(service.setStatus(id, req.status(), actor));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/users/{id}/invitation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public void cancelMemberInvitation(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        service.cancelMemberInvitation(id, actor);
    }

    @PostMapping("/users/{id}/invite")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse resendInvitation(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return UserResponse.from(service.resendInvitation(id, actor));
    }

    @PostMapping("/users/{id}/revoke-sessions")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserResponse revokeSessions(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return UserResponse.from(service.revokeSessions(id, actor));
    }

    @PostMapping("/users/{id}/reset-password")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public CredentialsResponse resetPassword(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal actor) {
        return CredentialsResponse.from(service.resetPassword(id, actor));
    }

    /** Changer SON mot de passe. Seule action permise avec un mot de passe provisoire. */
    @PostMapping("/account/password")
    @PreAuthorize("hasAuthority('CHANGE_PASSWORD')")
    public AuthResponse changeOwnPassword(@Valid @RequestBody ChangePasswordRequest req, @AuthenticationPrincipal AuthPrincipal actor,
                                          HttpServletResponse response) {
        AuthResponse result = service.changeOwnPassword(req.currentPassword(), req.newPassword(), actor);
        refreshCookie.setFor(response, result);
        return result;
    }
}
