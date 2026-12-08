package sn.mbotaay.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.UserService.Credentials;
import sn.mbotaay.service.UserService.UserView;

/** Objets d'échange de la gestion des utilisateurs. Le hash du mot de passe et les jetons ne sortent jamais. */
public final class UserDtos {

    private UserDtos() {}

    /**
     * role : rôle d'équipe (ignoré si memberId est fourni : le compte est alors un compte « membre »).
     * sendEmail : null = e-mail si le serveur sait en envoyer ; false = mot de passe provisoire remis à la main.
     */
    public record CreateUserRequest(@NotBlank @Size(max = 120) String fullName,
                                    @NotBlank @Email @Size(max = 200) String email,
                                    Role role, UUID memberId, Boolean sendEmail) {}

    public record ChangeUserRoleRequest(@NotNull Role role) {}

    public record ChangeUserStatusRequest(@NotNull UserStatus status) {}

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 10, max = 100) String newPassword) {}

    public record AccountProfileRequest(@Pattern(regexp = "^[FM]$") String sex) {}

    public record AccountProfileResponse(String sex) {}

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 200) String email) {}

    public record ResetPasswordRequest(@NotBlank @Size(max = 200) String token,
                                       @NotBlank @Size(min = 10, max = 100) String newPassword) {}

    public record TwoFactorStatus(boolean enabled, int recoveryCodesLeft) {}

    public record TwoFactorSetupResponse(String secret, String otpauthUri) {}

    public record TwoFactorCodeRequest(@NotBlank @Size(max = 32) String code) {}

    public record TwoFactorEnabledResponse(java.util.List<String> recoveryCodes, Dtos.AuthResponse session) {}

    public record TwoFactorDisableRequest(@NotBlank String password, @NotBlank @Size(max = 32) String code) {}

    public record AuthConfig(boolean passwordResetByEmail) {}

    public record UserOptions(boolean emailEnabled) {}

    public record UserResponse(UUID id, String fullName, String email, Role role, UserStatus status,
                               boolean mustChangePassword, boolean invitationPending, UUID memberId, String memberName,
                               boolean twoFactorEnabled, String sex) {
        public static UserResponse from(UserView v) {
            AppUser u = v.user();
            return new UserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getRole(), u.getStatus(),
                    u.isMustChangePassword(), u.isInvitationPending(), v.memberId(), v.memberName(), u.isTotpEnabled(), u.getSex());
        }
    }

    /** temporaryPassword : une seule fois, et seulement sans e-mail. invitationSent : le lien est parti par e-mail. */
    public record CredentialsResponse(UserResponse user, String temporaryPassword, boolean invitationSent) {
        public static CredentialsResponse from(Credentials c) {
            return new CredentialsResponse(UserResponse.from(c.view()), c.temporaryPassword(), c.invitationSent());
        }
    }
}
