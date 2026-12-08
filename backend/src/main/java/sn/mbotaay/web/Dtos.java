package sn.mbotaay.web;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import sn.mbotaay.domain.Enums.ConfirmationSource;
import sn.mbotaay.domain.Enums.Frequency;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.RotationMode;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Enums.TontineType;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.PenaltyRule;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.service.PaymentService;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.security.Role;

/** Objets d'échange de l'API. Les entités JPA ne sont jamais exposées directement. */
public final class Dtos {
    private Dtos() {}

    // ----- Authentification
    public record RegisterRequest(
            @NotBlank @Size(max = 120) String organizationName,
            @NotBlank @Size(max = 120) String adminFullName,
            @NotBlank @Email @Size(max = 200) String email,
            @NotBlank @Size(min = 10, max = 100) String password,
            @Pattern(regexp = "^[FM]$") String sex) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    /**
     * Connexion complète : token renseigné. Connexion en deux étapes : twoFactorRequired = true et challengeToken
     * (le token est alors absent et ne donne accès à rien).
     */
    public record AuthResponse(String token, long expiresInSeconds, UUID userId, String fullName,
                               Role role, UUID organizationId, boolean mustChangePassword,
                               Boolean twoFactorRequired, String challengeToken, @JsonIgnore String refreshToken,
                               boolean twoFactorEnrollmentRequired, String sex) {
        public AuthResponse(String token, long expiresInSeconds, UUID userId, String fullName,
                            Role role, UUID organizationId, boolean mustChangePassword,
                            Boolean twoFactorRequired, String challengeToken, String refreshToken) {
            this(token, expiresInSeconds, userId, fullName, role, organizationId, mustChangePassword,
                    twoFactorRequired, challengeToken, refreshToken, false, null);
        }

        public AuthResponse(String token, long expiresInSeconds, UUID userId, String fullName,
                            Role role, UUID organizationId, boolean mustChangePassword,
                            Boolean twoFactorRequired, String challengeToken, String refreshToken,
                            boolean twoFactorEnrollmentRequired) {
            this(token, expiresInSeconds, userId, fullName, role, organizationId, mustChangePassword,
                    twoFactorRequired, challengeToken, refreshToken, twoFactorEnrollmentRequired, null);
        }

        public AuthResponse(String token, long expiresInSeconds, UUID userId, String fullName,
                            Role role, UUID organizationId, boolean mustChangePassword,
                            Boolean twoFactorRequired, String challengeToken) {
            this(token, expiresInSeconds, userId, fullName, role, organizationId, mustChangePassword,
                    twoFactorRequired, challengeToken, null);
        }

        public AuthResponse(String token, long expiresInSeconds, UUID userId, String fullName,
                            Role role, UUID organizationId, boolean mustChangePassword) {
            this(token, expiresInSeconds, userId, fullName, role, organizationId, mustChangePassword, null, null);
        }

        public static AuthResponse challenge(String challengeToken) {
            return new AuthResponse(null, 0, null, null, null, null, false, true, challengeToken);
        }
    }

    public record TwoFactorLoginRequest(@NotBlank String challengeToken, @NotBlank @Size(max = 32) String code) {}

    // ----- Pagination
    public record PagedResponse<T>(List<T> content, long totalElements, int page, int size) {}

    // ----- Membres
    public record CreateMemberRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Pattern(regexp = "^[+0-9 .\\-()]{8,25}$", message = "numéro de téléphone invalide") String phone,
            @Pattern(regexp = "^[FM]$", message = "F ou M") String sex,
            @Size(max = 200) String address,
            @Size(max = 100) String profession,
            @Size(max = 100) String category,
            LocalDate joinedOn,
            @Size(max = 1000) String notes) {}

    public record ChangeMemberStatusRequest(@NotNull MemberStatus status, @Size(max = 500) String reason) {}

    public record MemberResponse(UUID id, String memberNumber, String firstName, String lastName, String phone,
                                 String sex, String address, String profession, String category, String notes,
                                 MemberStatus status, LocalDate joinedOn) {
        public static MemberResponse from(Member m) {
            return new MemberResponse(m.getId(), m.getMemberNumber(), m.getFirstName(), m.getLastName(),
                    m.getPhone(), m.getSex(), m.getAddress(), m.getProfession(), m.getCategory(), m.getNotes(),
                    m.getStatus(), m.getJoinedOn());
        }
    }

    /** Ligne d'un fichier d'import (CSV/Excel lu côté navigateur). Les valeurs sont validées côté serveur. */
    public record ImportRow(Integer line, String firstName, String lastName, String phone, String sex,
                            String address, String profession, String category, String joinedOn, String notes) {}

    public record ImportMembersRequest(@NotNull @Size(min = 1, max = 1000, message = "1 à 1000 lignes par import")
                                       List<ImportRow> rows, boolean dryRun) {}

    public record ImportRowError(int line, String message) {}

    public record ImportResult(boolean dryRun, int total, int valid, int created, List<ImportRowError> errors) {}

    public record MemberStats(java.util.Map<String, Long> byStatus, long total) {}

    // ----- Tontines
    public record CreateTontineRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String description,
            @NotNull TontineType type,
            @NotNull Frequency frequency,
            @Positive Long contributionAmountXof,
            @NotNull LocalDate startDate,
            LocalDate endDate,
            RotationMode rotationMode,
            @Valid PenaltyRule penaltyRule,
            @Size(max = 4000) String rules) {}

    public record ChangeTontineStatusRequest(@NotNull TontineStatus status, @Size(max = 500) String reason) {}

    /**
     * @param structureLocked type, fréquence, montant et date de démarrage ne sont plus modifiables (des échéances existent)
     * @param deletable       brouillon sans aucune donnée financière
     * @param nextStatuses    statuts atteignables depuis le statut actuel
     */
    public record TontineResponse(UUID id, String name, String description, TontineType type, Frequency frequency,
                                  Long contributionAmountXof, LocalDate startDate, LocalDate endDate,
                                  TontineStatus status, RotationMode rotationMode, PenaltyRule penaltyRule,
                                  String rules, long participants, long installments, boolean structureLocked,
                                  boolean deletable, List<TontineStatus> nextStatuses) {
        public static TontineResponse from(sn.mbotaay.service.TontineService.TontineView v) {
            Tontine t = v.tontine();
            return new TontineResponse(t.getId(), t.getName(), t.getDescription(), t.getType(), t.getFrequency(),
                    t.getContributionAmountXof(), t.getStartDate(), t.getEndDate(), t.getStatus(),
                    t.getRotationMode(), t.getPenaltyRule(), t.getRules(), v.participants(), v.installments(),
                    v.installments() > 0, v.deletable(), sn.mbotaay.service.TontineLifecycle.next(t.getStatus()));
        }
    }

    public record AddParticipantRequest(@NotNull UUID memberId, @Min(1) Integer rotationOrder) {}

    public record GenerateInstallmentsRequest(@Min(1) @Max(120) int cycles) {}

    public record InstallmentResponse(UUID id, UUID memberId, int cycleNo, LocalDate dueDate,
                                      long amountDueXof, long amountPaidXof, InstallmentStatus status) {
        public static InstallmentResponse from(Installment i) {
            return new InstallmentResponse(i.getId(), i.getMemberId(), i.getCycleNo(), i.getDueDate(),
                    i.getAmountDueXof(), i.getAmountPaidXof(), i.getStatus());
        }
    }

    public record BalanceResponse(UUID tontineId, long inXof, long outXof, long balanceXof) {}

    // ----- Paiements
    public record RecordPaymentRequest(
            @NotNull UUID installmentId,
            @NotNull @Positive Long amountXof,
            @NotNull PaymentMethod method,
            @Size(max = 100) String providerRef,
            @Size(max = 500) String note) {}

    public record PaymentPreviewRequest(@NotNull UUID installmentId,@NotNull @Positive Long amountXof) {}

    public record ReconcilePaymentRequest(@NotBlank @Size(max = 100) String providerRef) {}

    public record ReversePaymentRequest(@NotBlank @Size(min = 5, max = 500) String reason) {}

    public record PaymentResponse(UUID id, UUID installmentId, long amountXof, PaymentMethod method,
                                  PaymentStatus status, ConfirmationSource confirmationSource, String providerRef,
                                  String receiptNumber, java.time.Instant paidAt, long unappliedCreditXof,
                                  List<PaymentAllocationResponse> allocations, long advanceXof) {
        public static PaymentResponse from(Payment p, List<PaymentService.AllocationView> parts,long unappliedCreditXof) {
            // « avance » = ce qui a été reporté sur d'autres échéances que celle visée
            long advance = parts.stream().filter(a -> !a.installmentId().equals(p.getInstallmentId())).mapToLong(PaymentService.AllocationView::amountXof).sum();
            return new PaymentResponse(p.getId(), p.getInstallmentId(), p.getAmountXof(), p.getMethod(),
                    p.getStatus(), p.getConfirmationSource(), p.getProviderRef(),p.getReceiptNumber(),p.getPaidAt(),unappliedCreditXof,
                    parts.stream().map(a -> new PaymentAllocationResponse(a.installmentId(), a.cycleNo(), a.amountXof())).toList(), advance);
        }
    }

    /** Part d'un paiement sur une échéance (une avance en comporte plusieurs). */
    public record PaymentAllocationResponse(UUID installmentId, int cycleNo, long amountXof) {}

    // ----- Tableau de bord
    public record DashboardMonth(String month, long collectedXof) {}
    public record TontinePerformance(java.util.UUID tontineId, String name, long expectedXof,
                                      long collectedXof, long overdueXof) {}
    public record SearchResult(String type, String title, String subtitle, String href) {}
    public record DashboardSummary(long membersTotal, long membersActive, long tontinesActive, long tontinesTotal,
                                     long expectedXof, long collectedXof, long overdueXof,
                                     long inflowXof, long outflowXof, long balanceXof,
                                     long penaltiesAssessedXof, long penaltiesCollectedXof, long penaltiesOutstandingXof,
                                     java.util.List<DashboardMonth> monthlyCollections,
                                     java.util.List<TontinePerformance> tontinePerformance) {}
}
