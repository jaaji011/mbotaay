package sn.mbotaay.service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.AppUser;
import sn.mbotaay.domain.Enums.PenaltyExemptionStatus;
import sn.mbotaay.domain.Enums.PenaltyStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Penalty;
import sn.mbotaay.domain.PenaltyExemption;
import sn.mbotaay.repo.PenaltyExemptionRepository;
import sn.mbotaay.repo.PenaltyPaymentRepository;
import sn.mbotaay.repo.PenaltyRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;

@Service
public class PenaltyExemptionService {
    public record ExemptionView(UUID id,UUID penaltyId,long amountXof,String reason,PenaltyExemptionStatus status,
                                UUID requestedBy,String requestedByName,Instant requestedAt,UUID decidedBy,
                                String decidedByName,Instant decidedAt,String rejectionNote) {}
    private final PenaltyExemptionRepository exemptions;private final PenaltyRepository penalties;
    private final PenaltyPaymentRepository payments;private final NotificationDeliveryService notifications;
    private final UserRepository users;private final AuditService audit;
    public PenaltyExemptionService(PenaltyExemptionRepository exemptions,PenaltyRepository penalties,PenaltyPaymentRepository payments,
                                   NotificationDeliveryService notifications,UserRepository users,AuditService audit){
        this.exemptions=exemptions;this.penalties=penalties;this.payments=payments;this.notifications=notifications;this.users=users;this.audit=audit;
    }

    @Transactional
    public ExemptionView request(UUID penaltyId,long amountXof,String reason,AuthPrincipal actor){
        Penalty penalty=penalties.findByIdForUpdate(penaltyId).orElseThrow(()->new NotFoundException("Pénalité introuvable"));
        if(penalty.getStatus()!=PenaltyStatus.APPLIED)throw new BusinessRuleException("Une exonération après application concerne une pénalité déjà appliquée.");
        String note=PenaltyRules.requireReason(reason);
        if(amountXof<=0)throw new BusinessRuleException("Le montant à exonérer doit être positif.");
        if(exemptions.existsByPenaltyIdAndStatus(penaltyId,PenaltyExemptionStatus.PENDING))
            throw new ConflictException("Une demande d'exonération de cette pénalité attend déjà une décision.");
        long available=available(penalty);
        if(amountXof>available)throw new BusinessRuleException("Le montant dépasse le solde non encaissé pouvant être exonéré ("+available+" FCFA).");
        PenaltyExemption e=exemptions.saveAndFlush(new PenaltyExemption(penaltyId,amountXof,note,actor.userId()));
        Map<String,Object>d=new HashMap<>();d.put("amountXof",amountXof);d.put("reason",note);d.put("penaltyAmountXof",penalty.getAmountXof());
        audit.log(actor,"PENALTY_PARTIAL_EXEMPTION_REQUESTED","penalty_exemption",e.getId(),d);
        return view(e);
    }

    @Transactional
    public ExemptionView approve(UUID id,AuthPrincipal actor){
        PenaltyExemption e=exemptions.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Demande d'exonération introuvable"));
        Penalty p=penalties.findByIdForUpdate(e.getPenaltyId()).orElseThrow(()->new NotFoundException("Pénalité introuvable"));
        if(e.getStatus()!=PenaltyExemptionStatus.PENDING)throw new BusinessRuleException("Cette demande a déjà été décidée.");
        PenaltyRules.requireDifferentPerson(e.getRequestedBy(),actor.userId());
        long available=available(p);
        if(e.getAmountXof()>available)throw new ConflictException("Le solde a changé et ne permet plus cette exonération. Rechargez la demande.");
        e.approve(actor.userId());
        long remaining=available-e.getAmountXof();
        notifications.deliver(new NotificationMessage(p.getMemberId(),"Exonération de pénalité approuvée",
                e.getAmountXof()+" FCFA de votre pénalité ont été exonérés. Solde restant : "+remaining+" FCFA.",
                "penalty-exemption-approved:"+e.getId()));
        audit.log(actor,"PENALTY_PARTIAL_EXEMPTION_APPROVED","penalty_exemption",e.getId(),Map.of("amountXof",e.getAmountXof(),"remainingXof",remaining));
        return view(e);
    }

    @Transactional
    public ExemptionView reject(UUID id,String reason,AuthPrincipal actor){
        PenaltyExemption e=exemptions.findByIdForUpdate(id).orElseThrow(()->new NotFoundException("Demande d'exonération introuvable"));
        Penalty p=penalties.findByIdForUpdate(e.getPenaltyId()).orElseThrow(()->new NotFoundException("Pénalité introuvable"));
        if(e.getStatus()!=PenaltyExemptionStatus.PENDING)throw new BusinessRuleException("Cette demande a déjà été décidée.");
        PenaltyRules.requireDifferentPerson(e.getRequestedBy(),actor.userId());
        String note=PenaltyRules.requireReason(reason);e.reject(actor.userId(),note);
        notifications.deliver(new NotificationMessage(p.getMemberId(),"Demande d'exonération refusée",
                "Votre demande d'exonération de "+e.getAmountXof()+" FCFA a été refusée. Motif : "+note,
                "penalty-exemption-rejected:"+e.getId()));
        audit.log(actor,"PENALTY_PARTIAL_EXEMPTION_REJECTED","penalty_exemption",e.getId(),Map.of("amountXof",e.getAmountXof(),"reason",note));
        return view(e);
    }

    @Transactional(readOnly=true)
    public List<ExemptionView> list(UUID penaltyId){
        if(!penalties.existsById(penaltyId))throw new NotFoundException("Pénalité introuvable");
        return exemptions.findByPenaltyIdOrderByRequestedAtDesc(penaltyId).stream().map(this::view).toList();
    }

    private long available(Penalty p){
        long paid=payments.sumByPenaltyAndStatus(p.getId(),PaymentStatus.CONFIRMED);
        long pending=payments.sumByPenaltyAndStatus(p.getId(),PaymentStatus.PENDING_VERIFICATION);
        long waived=exemptions.sumByPenaltyAndStatus(p.getId(),PenaltyExemptionStatus.APPROVED);
        return Math.max(0,p.getAmountXof()-paid-pending-waived);
    }
    private ExemptionView view(PenaltyExemption e){
        Map<UUID,String> names=users.findAllById(java.util.stream.Stream.of(e.getRequestedBy(),e.getDecidedBy()).filter(java.util.Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(AppUser::getId,AppUser::getFullName));
        return new ExemptionView(e.getId(),e.getPenaltyId(),e.getAmountXof(),e.getReason(),e.getStatus(),e.getRequestedBy(),
                names.get(e.getRequestedBy()),e.getRequestedAt(),e.getDecidedBy(),names.get(e.getDecidedBy()),e.getDecidedAt(),e.getRejectionNote());
    }
}
