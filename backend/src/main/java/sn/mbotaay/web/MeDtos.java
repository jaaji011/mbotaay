package sn.mbotaay.web;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.List;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.PaymentMethod;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.PayoutStatus;

/** « Mon espace » : ce qu'un membre voit de lui-même, et rien d'autre. */
public final class MeDtos {

    private MeDtos() {}

    public record MyInstallment(UUID id, UUID tontineId, String tontineName, int cycleNo, LocalDate dueDate, long amountDueXof,
                                long amountPaidXof, long remainingXof, InstallmentStatus status, boolean overdue) {}

    public record NotificationView(UUID id,String title,String message,Instant createdAt) {}

    public record NotificationPreferences(boolean smsOptIn, boolean whatsappOptIn) {}
    public record UpdateNotificationPreferences(@NotNull Boolean smsOptIn, @NotNull Boolean whatsappOptIn) {}

    /** Un paiement du membre. cycles : échéances soldées par ce paiement ; advanceXof : part reportée sur les échéances suivantes (avance). Ne montre ni qui l'a saisi, ni les références internes. */
    public record MyPayment(UUID id, UUID tontineId, String tontineName, List<Integer> cycles, long advanceXof, long unappliedCreditXof, long amountXof, PaymentMethod method,
                            PaymentStatus status, String receiptNumber, Instant paidAt) {}

    /**
     * Un tour du membre comme bénéficiaire. scheduled = pas encore versé (« Prévu ») ; sinon amountXof est le montant reçu.
     */
    public record MyPayout(UUID id, String tontineName, int cycleNo, PayoutStatus status, long amountXof, Instant paidAt) {}

    /** Pénalité de retard VALIDÉE, à la charge du membre (les propositions non validées et les exonérations n'apparaissent pas). */
    public record MyPenalty(UUID id, String tontineName, int cycleNo, int lateDays, long amountXof,long paidXof,long waivedXof,long remainingXof,Instant validatedAt) {}

    /** linked = false : le compte n'est relié à aucune fiche membre (rien à afficher). */
    public record MySpaceResponse(boolean linked, String fullName, String memberNumber, long totalDueXof,
                                  long totalPaidXof, long totalOverdueXof, List<MyInstallment> installments,
                                  List<MyPayment> payments, List<MyPayout> payouts,
                                  List<MyPenalty> penalties, long totalPenaltiesXof) {}

    /** Ligne consultable par un membre pour la traçabilité des cotisations de son association. */
    public record CommunityContribution(UUID id, Instant paidAt, String memberName, String memberNumber,
                                        String tontineName, Integer cycleNo, long amountXof, PaymentMethod method,
                                        PaymentStatus status, String receiptNumber) {}

    public record CommunityContributionPage(boolean linked, List<CommunityContribution> content, long totalElements,
                                            int page, int size, int totalPages) {}

    public record CommunityInstallment(String memberName, String memberNumber, String tontineName, int cycleNo,
                                       LocalDate dueDate, long amountDueXof, long amountPaidXof, InstallmentStatus status) {}
    public record CommunityInstallmentPage(List<CommunityInstallment> content, long totalElements, int page, int totalPages) {}
}
