package sn.mbotaay.web;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import sn.mbotaay.domain.Enums.ParticipantStatus;
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.domain.Enums.RotationMode;
import sn.mbotaay.domain.Payout;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.PayoutLifecycle;
import sn.mbotaay.service.PayoutService.ParticipantView;
import sn.mbotaay.service.PayoutService.PayoutView;
import sn.mbotaay.service.PayoutService.RotationView;

/** Objets d'échange des bénéficiaires et de l'ordre de passage. */
public final class PayoutDtos {

    private PayoutDtos() {}

    public record SetRotationRequest(@NotEmpty List<UUID> memberIds) {}

    public record PayoutReasonRequest(@Size(max = 500) String reason) {}

    public record ParticipantResponse(UUID memberId, String memberNumber, String fullName, String phone,
                                      Integer rotationOrder, ParticipantStatus status) {
        static ParticipantResponse from(ParticipantView v) {
            return new ParticipantResponse(v.member().getId(), v.member().getMemberNumber(),
                    v.member().getFirstName() + " " + v.member().getLastName(), v.member().getPhone(),
                    v.participant().getRotationOrder(), v.participant().getStatus());
        }
    }

    /** locked : l'ordre ne peut plus changer (des distributions existent). */
    public record RotationResponse(RotationMode mode, boolean locked, List<ParticipantResponse> participants) {
        public static RotationResponse from(RotationView v) {
            return new RotationResponse(v.mode(), v.locked(), v.participants().stream().map(ParticipantResponse::from).toList());
        }
    }

    /** actions : ce que CET utilisateur peut faire maintenant (statut + droits + quatre yeux). */
    public record PayoutResponse(UUID id, UUID tontineId, int cycleNo, UUID beneficiaryMemberId, String beneficiaryName,
                                 long expectedXof, Long distributedXof, PayoutStatus status,
                                 String createdByName, String validatedByName,
                                 Instant distributedAt, Instant createdAt, List<String> actions) {
        public static PayoutResponse from(PayoutView v, AuthPrincipal actor) {
            return from(v,actor,actor.role().permissions());
        }
        public static PayoutResponse from(PayoutView v, AuthPrincipal actor, java.util.Set<sn.mbotaay.security.Permission> permissions) {
            Payout p = v.payout();
            List<String> actions = PayoutLifecycle.actionsFor(p.getStatus(), p.getCreatedBy(), actor.userId(),
                    permissions).stream().map(Enum::name).toList();
            return new PayoutResponse(p.getId(), p.getTontineId(), p.getCycleNo(), p.getBeneficiaryMemberId(),
                    v.beneficiaryName(), p.getExpectedXof(), p.getDistributedXof(), p.getStatus(),
                    v.createdByName(), v.validatedByName(), p.getDistributedAt(), p.getCreatedAt(), actions);
        }
    }
}
