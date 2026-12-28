package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.JwtService;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.web.Dtos.AuthResponse;

/**
 * Comptes de l'association. L'organisation vient toujours du jeton (jamais d'une donnée envoyée) et la RLS
 * empêche d'atteindre les comptes d'une autre association. Aucun mot de passe ni lien n'est écrit dans le journal d'audit.
 * Toute action qui change l'accès d'un compte (désactivation, rôle, réinitialisation) révoque ses sessions ouvertes.
 */
@Service
public class UserService {

    /** Un compte et, s'il est relié à une fiche, le membre correspondant. */
    public record UserView(AppUser user, UUID memberId, String memberName) {}

    /**
     * Résultat d'une création ou d'une réinitialisation. temporaryPassword n'existe que si la remise se fait à la main
     * (une seule fois) ; invitationSent : un lien a été envoyé par e-mail, aucun mot de passe n'a circulé.
     */
    public record Credentials(UserView view, String temporaryPassword, boolean invitationSent) {}

    private final UserRepository users;
    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final MailService mail;
    private final TokenStore tokens;
    private final RefreshTokenService refreshTokens;
    private final EntityManager em;
    private final String publicUrl;
    private final int invitationHours;

    public UserService(UserRepository users, MemberRepository members, PasswordEncoder encoder, JwtService jwt,
                       AuditService audit, MailService mail, TokenStore tokens, EntityManager em,
                       RefreshTokenService refreshTokens,
                       @Value("${app.public-url}") String publicUrl,
                       @Value("${app.invitation-ttl-hours:72}") int invitationHours) {
        this.users = users;
        this.members = members;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.mail = mail;
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
        this.em = em;
        this.publicUrl = publicUrl;
        this.invitationHours = invitationHours;
    }

    public boolean emailEnabled() {
        return mail.enabled();
    }

    @Transactional(readOnly = true)
    public String accountSex(AuthPrincipal actor) {
        return users.findById(actor.userId()).orElseThrow(() -> new NotFoundException("Utilisateur introuvable")).getSex();
    }

    @Transactional
    public String updateAccountSex(String sex, AuthPrincipal actor) {
        AppUser user = users.findById(actor.userId()).orElseThrow(() -> new NotFoundException("Utilisateur introuvable"));
        user.setSex(sex);
        return user.getSex();
    }

    @Transactional(readOnly = true)
    public List<UserView> list() {
        List<AppUser> all = users.findAll(Sort.by("fullName"));
        Map<UUID, Member> byUser = members.findByUserIdIn(all.stream().map(AppUser::getId).toList()).stream()
                .collect(Collectors.toMap(Member::getUserId, Function.identity()));
        return all.stream().map(u -> view(u, byUser.get(u.getId()))).toList();
    }

    /**
     * Crée un accès. Avec memberId : compte « membre » relié à la fiche (rôle MEMBER). Sinon : un rôle d'équipe.
     * sendEmail (par défaut : oui si l'envoi est configuré) : invitation par lien, sans mot de passe qui circule.
     * Sinon : mot de passe provisoire, à remettre à la main et à changer à la première connexion.
     */
    @Transactional
    public Credentials create(String fullName, String phone, String email, Role role, UUID memberId, Boolean sendEmail, AuthPrincipal actor) {
        Member member = null;
        Role finalRole = role;
        if (memberId != null) {
            member = members.findById(memberId).orElseThrow(() -> new NotFoundException("Membre introuvable"));
            if (member.getStatus() != MemberStatus.ACTIVE) {
                throw new BusinessRuleException("Seul un membre actif peut avoir un accès.");
            }
            if (member.getUserId() != null) {
                throw new ConflictException("Ce membre a déjà un accès.");
            }
            finalRole = Role.MEMBER;
        } else {
            UserRules.requireAssignable(role);
        }
        String accountPhone = PhoneNormalizer.e164(phone, "221");
        if (accountPhone == null) throw new BusinessRuleException("Numéro de téléphone invalide.");
        if (!users.findForPhoneLogin(accountPhone).isEmpty()) {
            throw new ConflictException("Un compte existe déjà avec ce numéro de téléphone.");
        }
        String mailAddress = email == null || email.isBlank() ? null : email.trim().toLowerCase(Locale.ROOT);
        if (mailAddress == null) throw new BusinessRuleException("Une adresse e-mail est requise pour l'identifiant de connexion.");
        boolean byMail = Boolean.TRUE.equals(sendEmail) || (sendEmail == null && mail.enabled() && mailAddress != null);
        if (byMail && !mail.enabled()) {
            throw new BusinessRuleException("L'envoi d'e-mails n'est pas configuré sur ce serveur : remettez un mot de passe provisoire.");
        }
        if (byMail && mailAddress == null) throw new BusinessRuleException("Un e-mail est requis pour envoyer une invitation.");
        if (mailAddress != null && !users.findForLogin(mailAddress).isEmpty()) {
            throw new ConflictException("Un compte existe déjà avec cet e-mail.");
        }

        AppUser u = new AppUser();
        u.setOrganizationId(actor.organizationId());
        u.setEmail(mailAddress);
        u.setPhone(accountPhone);
        u.setFullName(fullName.trim());
        u.setRole(finalRole);
        if (member != null) u.setSex(member.getSex());
        String temp = null;
        if (byMail) {
            // Mot de passe aléatoire que personne ne connaît : le compte ne s'ouvre qu'avec le lien reçu par e-mail.
            u.setPasswordHash(encoder.encode(UserRules.temporaryPassword() + UserRules.temporaryPassword()));
            u.setInvitationPending(true);
        } else {
            temp = UserRules.temporaryPassword();
            u.setPasswordHash(encoder.encode(temp));
            u.setMustChangePassword(true);
        }
        users.saveAndFlush(u);
        if (member != null) {
            member.setUserId(u.getId());
            members.saveAndFlush(member);
        }
        if (byMail) {
            sendInvitation(u, actor);
        }
        Map<String, Object> d = new HashMap<>();
        d.put("phone", accountPhone);
        if (mailAddress != null) d.put("email", mailAddress);
        d.put("role", finalRole.name());
        d.put("delivery", byMail ? "EMAIL_LINK" : "TEMPORARY_PASSWORD");
        if (member != null) {
            d.put("memberId", member.getId().toString());
        }
        audit.log(actor, "USER_CREATED", "app_user", u.getId(), d);
        return new Credentials(view(u, member), temp, byMail);
    }

    /** Corrige les coordonnées d'une invitation avant son acceptation. */
    @Transactional
    public UserView editInvitation(UUID id, String fullName, String email, String phone, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        if (!u.isInvitationPending()) throw new BusinessRuleException("Cette invitation a déjà été acceptée.");
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String normalizedPhone = PhoneNormalizer.e164(phone, "221");
        if (normalizedPhone == null) throw new BusinessRuleException("Numéro de téléphone invalide.");
        if (users.findForLogin(normalizedEmail).stream().anyMatch(row -> !row.getId().equals(id))) {
            throw new ConflictException("Un compte existe déjà avec cet e-mail.");
        }
        if (users.findForPhoneLogin(normalizedPhone).stream().anyMatch(row -> !row.getId().equals(id))) {
            throw new ConflictException("Un compte existe déjà avec ce numéro de téléphone.");
        }
        boolean emailChanged = !normalizedEmail.equals(u.getEmail());
        if (emailChanged && !tokens.invalidatePendingInvitation(id, actor.organizationId())) {
            throw new BusinessRuleException("Cette invitation n'est plus en attente. Actualisez la liste.");
        }
        u.setFullName(fullName.trim());
        u.setEmail(normalizedEmail);
        u.setPhone(normalizedPhone);
        audit.log(actor, "USER_INVITATION_UPDATED", "app_user", id, Map.of("emailChanged", emailChanged));
        return view(u);
    }

    /** Renvoie le lien à un utilisateur invité qui n'a pas encore choisi son mot de passe. */
    @Transactional
    public UserView resendInvitation(UUID id, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        if (!u.isInvitationPending()) {
            throw new BusinessRuleException("Cet utilisateur a déjà choisi son mot de passe.");
        }
        if (!mail.enabled()) {
            throw new BusinessRuleException("L'envoi d'e-mails n'est pas configuré sur ce serveur.");
        }
        sendInvitation(u, actor);
        audit.log(actor, "USER_INVITATION_RESENT", "app_user", u.getId(), new HashMap<>());
        return view(u);
    }

    @Transactional
    public UserView changeRole(UUID id, Role role, AuthPrincipal actor) {
        UserRules.requireAssignable(role);
        AppUser u = target(id, actor);
        UserRules.requireRoleChangeable(u.getRole());
        Role before = u.getRole();
        u.setRole(role);
        u.revokeSessions();   // la personne se reconnecte avec ses nouveaux droits
        Map<String, Object> d = new HashMap<>();
        d.put("from", before.name());
        d.put("to", role.name());
        audit.log(actor, "USER_ROLE_CHANGED", "app_user", u.getId(), d);
        return view(u);
    }

    /** Désactiver coupe l'accès IMMÉDIATEMENT (le jeton est refusé à la requête suivante), y compris après une réactivation. */
    @Transactional
    public UserView setStatus(UUID id, UserStatus status, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        UserStatus before = u.getStatus();
        if (status == UserStatus.DISABLED && u.isInvitationPending()
                && !tokens.invalidatePendingInvitation(id, actor.organizationId())) {
            throw new BusinessRuleException("Cette invitation a changé. Actualisez la liste.");
        }
        u.setStatus(status);
        u.revokeSessions();
        Map<String, Object> d = new HashMap<>();
        d.put("from", before.name());
        d.put("to", status.name());
        audit.log(actor, "USER_STATUS_CHANGED", "app_user", u.getId(), d);
        return view(u);
    }

    /** Annule un compte membre encore invité. La fiche et ses opérations financières sont conservées. */
    @Transactional
    public void cancelMemberInvitation(UUID id, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        if (u.getRole() != Role.MEMBER || !u.isInvitationPending()) {
            throw new BusinessRuleException("Seule une invitation de membre en attente peut être supprimée.");
        }
        boolean removed = Boolean.TRUE.equals(em.createNativeQuery("select cancel_pending_member_invitation(:u, :o)")
                .setParameter("u", id).setParameter("o", actor.organizationId()).getSingleResult());
        if (!removed) throw new BusinessRuleException("Cette invitation n'est plus en attente. Actualisez la liste.");
        audit.log(actor, "MEMBER_INVITATION_CANCELLED", "app_user", id, new HashMap<>());
    }

    /** Déconnecte le compte de tous ses appareils, tout de suite. */
    @Transactional
    public UserView revokeSessions(UUID id, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        u.revokeSessions();
        audit.log(actor, "USER_SESSIONS_REVOKED", "app_user", u.getId(), new HashMap<>());
        return view(u);
    }

    @Transactional
    public Credentials resetPassword(UUID id, AuthPrincipal actor) {
        AppUser u = target(id, actor);
        String temp = UserRules.temporaryPassword();
        u.setPasswordHash(encoder.encode(temp));
        u.setMustChangePassword(true);
        u.setInvitationPending(false);
        u.revokeSessions();
        audit.log(actor, "USER_PASSWORD_RESET", "app_user", u.getId(), new HashMap<>());
        return new Credentials(view(u), temp, false);
    }

    /** Changement de SON mot de passe (volontaire, ou obligatoire après un mot de passe provisoire). Les autres sessions sont révoquées. */
    @Transactional
    public AuthResponse changeOwnPassword(String current, String candidate, AuthPrincipal actor) {
        AppUser u = users.findById(actor.userId()).orElseThrow(() -> new NotFoundException("Utilisateur introuvable"));
        if (!encoder.matches(current, u.getPasswordHash())) {
            throw new BusinessRuleException("Le mot de passe actuel est incorrect.");
        }
        UserRules.validateNewPassword(current, candidate);
        u.setPasswordHash(encoder.encode(candidate));
        u.setMustChangePassword(false);
        u.revokeSessions();
        audit.log(actor, "USER_PASSWORD_CHANGED", "app_user", u.getId(), new HashMap<>());
        em.flush();
        String refreshToken = refreshTokens.issue(u.getId(), u.getTokenVersion(), false);
        return new AuthResponse(jwt.issue(u.getId(), u.getOrganizationId(), u.getRole(), u.getTokenVersion()), jwt.ttlSeconds(),
                u.getId(), u.getFullName(), u.getRole(), u.getOrganizationId(), false, refreshToken, u.getSex());
    }

    // ---------------------------------------------------------------- internes

    private void sendInvitation(AppUser u, AuthPrincipal actor) {
        String token = TokenCodec.newToken();
        if (!tokens.issue(u.getId(), TokenCodec.hash(token), "INVITE", invitationHours * 60)) {
            throw new BusinessRuleException("Une invitation vient d'être envoyée : patientez une minute avant d'en envoyer une autre.");
        }
        Organization org = em.find(Organization.class, actor.organizationId());
        String orgName = org == null ? "votre association" : org.getName();
        mail.send(u.getEmail(), MailTemplates.invitationSubject(orgName),
                MailTemplates.invitationBody(u.getFullName(), orgName, MailTemplates.link(publicUrl, token), invitationHours));
    }

    private AppUser target(UUID id, AuthPrincipal actor) {
        AppUser u = users.findById(id).orElseThrow(() -> new NotFoundException("Utilisateur introuvable"));
        UserRules.requireManageable(u.getId(), u.getRole(), actor.userId());
        return u;
    }

    private UserView view(AppUser u) {
        return view(u, members.findByUserId(u.getId()).orElse(null));
    }

    private static UserView view(AppUser u, Member m) {
        return new UserView(u, m == null ? null : m.getId(), m == null ? null : m.getFirstName() + " " + m.getLastName());
    }
}
