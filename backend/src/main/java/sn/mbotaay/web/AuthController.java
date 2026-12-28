package sn.mbotaay.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import sn.mbotaay.service.AuthService;
import sn.mbotaay.service.AuthThrottle;
import sn.mbotaay.service.PasswordRecoveryService;
import sn.mbotaay.service.RefreshTokenService;
import sn.mbotaay.web.Dtos.AuthResponse;
import sn.mbotaay.web.UserDtos.AuthConfig;
import sn.mbotaay.web.UserDtos.ForgotPasswordRequest;
import sn.mbotaay.web.UserDtos.ResetPasswordRequest;
import sn.mbotaay.web.Dtos.LoginRequest;
import sn.mbotaay.web.Dtos.RegisterRequest;
import sn.mbotaay.web.Dtos.RegistrationCodeRequest;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService auth;
    private final PasswordRecoveryService recovery;

    private final AuthThrottle throttle;
    private final RefreshTokenService refreshTokens;
    private final RefreshCookieService refreshCookie;

    public AuthController(AuthService auth, PasswordRecoveryService recovery, AuthThrottle throttle,
                          RefreshTokenService refreshTokens, RefreshCookieService refreshCookie) {
        this.throttle = throttle;
        this.auth = auth;
        this.recovery = recovery;
        this.refreshTokens = refreshTokens;
        this.refreshCookie = refreshCookie;
    }

    /** Ce que le serveur sait faire (pour adapter l'écran de connexion). */
    @GetMapping("/config")
    public AuthConfig config() {
        return new AuthConfig(recovery.resetByEmailAvailable(), auth.emailVerificationAvailable());
    }

    /** Toujours 202, que le compte existe ou non. */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest req, HttpServletRequest http) {
        throttle.countForgotPassword(throttle.ip(http));
        recovery.requestReset(req.email());
    }

    /** Définit le mot de passe à partir d'un lien d'invitation ou de réinitialisation. */
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest req, HttpServletRequest http) {
        throttle.countReset(throttle.ip(http));
        recovery.complete(req.token(), req.newPassword());
    }

    @PostMapping("/register/request-code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestRegistrationCode(@Valid @RequestBody RegistrationCodeRequest req, HttpServletRequest http) {
        auth.requestRegistrationCode(req.email(), throttle.ip(http));
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http, HttpServletResponse response) {
        AuthResponse result = auth.register(req, throttle.ip(http));
        if (result.challengeToken() == null) refreshCookie.setFor(response, result);
        return result;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse response) {
        AuthResponse result = auth.login(req, throttle.ip(http));
        if (result.challengeToken() == null) refreshCookie.setFor(response, result);
        return result;
    }

    public record AdminCodeRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2048) String challengeToken,
            @jakarta.validation.constraints.Pattern(regexp = "[0-9]{6}") @jakarta.validation.constraints.NotNull String code) {}

    @PostMapping("/login/admin-code")
    public AuthResponse verifyAdmin(@Valid @RequestBody AdminCodeRequest req, HttpServletRequest http,
                                    HttpServletResponse response) {
        AuthResponse result = auth.verifyAdminLogin(req.challengeToken(), req.code(), throttle.ip(http));
        refreshCookie.setFor(response, result);
        return result;
    }
    /** Renouvelle et effectue la rotation du jeton opaque à usage unique. */
    @PostMapping("/refresh")
    public AuthResponse refresh(HttpServletRequest request, HttpServletResponse response) {
        AuthResponse result = refreshTokens.rotate(refreshCookie.read(request));
        if (result.challengeToken() == null) refreshCookie.setFor(response, result);
        return result;
    }

    /** Révoque la famille de jetons de renouvellement de cet appareil. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        refreshTokens.revoke(refreshCookie.read(request));
        refreshCookie.clear(response);
    }
}
