package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Comparator;
import java.util.Set;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.Direction;
import sn.mbotaay.domain.Enums.Frequency;
import sn.mbotaay.domain.Enums.ExpenseStatus;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.LoanStatus;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Enums.ParticipantStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Enums.PayoutStatus;
import sn.mbotaay.domain.Enums.RotationMode;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.domain.PaymentAllocation;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.domain.TontineParticipant;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.ExpenseRepository;
import sn.mbotaay.repo.LoanContractRepository;
import sn.mbotaay.repo.LedgerRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.ParticipantRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.PaymentAllocationRepository;
import sn.mbotaay.repo.PayoutRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.ConflictException;
import sn.mbotaay.service.Exceptions.NotFoundException;
import sn.mbotaay.web.Dtos.BalanceResponse;
import sn.mbotaay.web.Dtos.CreateTontineRequest;

/**
 * Gestion des tontines. Règles par statut : voir {@link TontineLifecycle}.
 * Aucune donnée financière n'est jamais supprimée : une tontine utilisée se clôture, un brouillon vide se supprime.
 */
@Service
public class TontineService {

    private static final int MAX_GENERATED_INSTALLMENTS = 5_000;
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");

    /** Une tontine et les chiffres utiles à l'affichage (participants, échéances, suppression possible). */
    public record TontineView(Tontine tontine, long participants, long installments, boolean deletable) {}

    private final TontineRepository tontines;
    private final MemberRepository members;
    private final ParticipantRepository participants;
    private final InstallmentRepository installments;
    private final PaymentRepository payments;
    private final LedgerRepository ledger;
    private final PayoutRepository payouts;
    private final AuditService audit;
    private final ExpenseRepository expenses;
    private final LoanContractRepository loans;
    private final PaymentAllocationRepository allocations;
    private final EntityManager em;
    private final SubscriptionLimitService subscriptionLimits;

    public TontineService(TontineRepository tontines, MemberRepository members, ParticipantRepository participants,
                          InstallmentRepository installments, PaymentRepository payments, LedgerRepository ledger,
                          PayoutRepository payouts, AuditService audit, ExpenseRepository expenses, LoanContractRepository loans,
                          PaymentAllocationRepository allocations, EntityManager em,
                          SubscriptionLimitService subscriptionLimits) {
        this.tontines = tontines;
        this.members = members;
        this.participants = participants;
        this.installments = installments;
        this.payments = payments;
        this.ledger = ledger;
        this.payouts = payouts;
        this.audit = audit;
        this.expenses = expenses;
        this.loans = loans;
        this.allocations=allocations;
        this.em=em;
        this.subscriptionLimits = subscriptionLimits;
    }

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public List<TontineView> list() {
        Map<UUID, Long> parts = toMap(participants.countGroupedByTontine(ParticipantStatus.ACTIVE));
        Map<UUID, Long> insts = toMap(installments.countGroupedByTontine());
        return tontines.findAll(Sort.by(Sort.Direction.DESC, "startDate").and(Sort.by("name"))).stream()
                .map(t -> new TontineView(t, parts.getOrDefault(t.getId(), 0L), insts.getOrDefault(t.getId(), 0L),
                        isDeletable(t)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Tontine get(UUID id) {
        return tontines.findById(id).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
    }

    @Transactional(readOnly = true)
    public TontineView view(UUID id) {
        return viewOf(get(id));
    }

    // ------------------------------------------------------------------ écriture

    @Transactional
    public TontineView create(CreateTontineRequest r, AuthPrincipal actor) {
        checkDates(r);
        subscriptionLimits.assertCanCreateTontine(actor.organizationId());
        Tontine t = new Tontine();
        t.setName(r.name().trim());
        t.setDescription(blankToNull(r.description()));
        t.setType(r.type());
        t.setFrequency(r.frequency());
        t.setContributionAmountXof(r.contributionAmountXof());
        t.setStartDate(r.startDate());
        t.setEndDate(r.endDate());
        t.setRotationMode(r.rotationMode() == null ? RotationMode.MANUAL : r.rotationMode());
        t.setPenaltyRule(r.penaltyRule());
        t.setRules(blankToNull(r.rules()));
        tontines.saveAndFlush(t);
        audit.log(actor, "TONTINE_CREATED", "tontine", t.getId(), Map.of("name", t.getName()));
        return viewOf(t);
    }

    /**
     * Modification selon le statut :
     * - clôturée : lecture seule ;
     * - dès que des échéances existent : type, fréquence, montant et date de démarrage sont verrouillés
     *   (elles ont été calculées avec) ; le reste (nom, règles, pénalités, rotation, date de fin) reste modifiable.
     */
    @Transactional
    public TontineView update(UUID id, CreateTontineRequest r, AuthPrincipal actor) {
        Tontine t = get(id);
        if (!TontineLifecycle.isEditable(t.getStatus())) {
            throw new BusinessRuleException("Une tontine clôturée est en lecture seule.");
        }
        checkDates(r);

        if (installments.countByTontineId(id) > 0) {
            List<String> locked = new ArrayList<>();
            if (r.type() != t.getType()) locked.add("le type");
            if (r.frequency() != t.getFrequency()) locked.add("la fréquence");
            if (!Objects.equals(r.contributionAmountXof(), t.getContributionAmountXof())) locked.add("le montant de la cotisation");
            if (!r.startDate().equals(t.getStartDate())) locked.add("la date de démarrage");
            if (!locked.isEmpty()) {
                throw new BusinessRuleException("Des échéances existent déjà : on ne peut plus modifier "
                        + String.join(", ", locked) + ".");
            }
            LocalDate lastDue = installments.maxDueDate(id);
            if (r.endDate() != null && lastDue != null && r.endDate().isBefore(lastDue)) {
                throw new BusinessRuleException("La date de clôture ne peut pas précéder la dernière échéance (" + lastDue + ").");
            }
        }

        List<String> changed = new ArrayList<>();
        track(changed, "name", t.getName(), r.name().trim());
        track(changed, "description", t.getDescription(), blankToNull(r.description()));
        track(changed, "type", t.getType(), r.type());
        track(changed, "frequency", t.getFrequency(), r.frequency());
        track(changed, "contributionAmountXof", t.getContributionAmountXof(), r.contributionAmountXof());
        track(changed, "startDate", t.getStartDate(), r.startDate());
        track(changed, "endDate", t.getEndDate(), r.endDate());
        track(changed, "rotationMode", t.getRotationMode(), r.rotationMode() == null ? RotationMode.MANUAL : r.rotationMode());
        track(changed, "penaltyRule", t.getPenaltyRule(), r.penaltyRule());
        track(changed, "rules", t.getRules(), blankToNull(r.rules()));

        t.setName(r.name().trim());
        t.setDescription(blankToNull(r.description()));
        t.setType(r.type());
        t.setFrequency(r.frequency());
        t.setContributionAmountXof(r.contributionAmountXof());
        t.setStartDate(r.startDate());
        t.setEndDate(r.endDate());
        t.setRotationMode(r.rotationMode() == null ? RotationMode.MANUAL : r.rotationMode());
        t.setPenaltyRule(r.penaltyRule());
        t.setRules(blankToNull(r.rules()));
        tontines.saveAndFlush(t);
        audit.log(actor, "TONTINE_UPDATED", "tontine", t.getId(), Map.of("name", t.getName(), "changed", changed));
        return viewOf(t);
    }

    /**
     * Changement de statut (voir {@link TontineLifecycle}).
     * Activer : au moins un participant. Suspendre ou clôturer : motif obligatoire.
     * Clôturer : refusé tant qu'une échéance est échue et impayée ou partiellement payée, ou qu'un paiement mobile
     * attend sa vérification ; les échéances à venir non payées sont alors annulées.
     */
    @Transactional
    public TontineView changeStatus(UUID id, TontineStatus target, String reason, AuthPrincipal actor) {
        Tontine t = get(id);
        TontineStatus from = t.getStatus();
        if (!TontineLifecycle.canTransition(from, target)) {
            throw new BusinessRuleException("Passage impossible de « " + from + " » à « " + target + " ».");
        }
        if (TontineLifecycle.needsReason(target) && (reason == null || reason.isBlank())) {
            throw new BusinessRuleException("Un motif est obligatoire pour ce changement de statut.");
        }
        if (from == TontineStatus.DRAFT && target == TontineStatus.ACTIVE
                && participants.countByTontineIdAndStatus(id, ParticipantStatus.ACTIVE) == 0) {
            throw new BusinessRuleException("Ajoutez au moins un participant avant d'activer la tontine.");
        }

        int cancelled = 0;
        int cancelledPayouts = 0;
        if (target == TontineStatus.CLOSED) {
            LocalDate today = LocalDate.now(DAKAR);
            if (installments.countBlockingClose(id, InstallmentStatus.PARTIAL, InstallmentStatus.PENDING, today) > 0) {
                throw new BusinessRuleException(
                        "Des échéances échues impayées ou partiellement payées restent à solder avant la clôture.");
            }
            if (payments.existsByTontineIdAndStatus(id, PaymentStatus.PENDING_VERIFICATION)) {
                throw new BusinessRuleException(
                        "Des paiements mobiles attendent leur vérification : confirmez-les ou rejetez-les avant la clôture.");
            }
            if (payouts.existsByTontineIdAndStatus(id, PayoutStatus.VALIDATED)) {
                throw new BusinessRuleException(
                        "Une distribution validée attend son versement : versez-la ou annulez-la avant la clôture.");
            }
            if (loans.existsByTontineIdAndStatusIn(id, List.of(LoanStatus.PENDING_VALIDATION, LoanStatus.ACTIVE))) {
                throw new BusinessRuleException("Un prêt ou financement de cette tontine reste à valider ou à solder avant la clôture.");
            }
            if (expenses.existsByTontineIdAndStatus(id, ExpenseStatus.PENDING_VALIDATION)) {
                throw new BusinessRuleException("Une dépense de cette tontine attend sa validation avant la clôture.");
            }
            cancelledPayouts = payouts.cancelOpen(id, PayoutStatus.CANCELLED,
                    java.util.EnumSet.of(PayoutStatus.PLANNED, PayoutStatus.PENDING_VALIDATION));
            cancelled = installments.cancelUpcoming(id, InstallmentStatus.CANCELLED, InstallmentStatus.PENDING, today);
        }

        t.setStatus(target);
        tontines.saveAndFlush(t);
        Map<String, Object> details = new HashMap<>();
        details.put("from", from.name());
        details.put("to", target.name());
        if (reason != null && !reason.isBlank()) {
            details.put("reason", reason.trim());
        }
        if (cancelled > 0) {
            details.put("cancelledInstallments", cancelled);
        }
        if (cancelledPayouts > 0) {
            details.put("cancelledPayouts", cancelledPayouts);
        }
        audit.log(actor, "TONTINE_STATUS_CHANGED", "tontine", t.getId(), details);
        return viewOf(t);
    }

    /** Suppression : brouillon uniquement, et seulement s'il n'a aucune donnée financière. */
    @Transactional
    public void delete(UUID id, AuthPrincipal actor) {
        Tontine t = get(id);
        if (!TontineLifecycle.isDeletable(t.getStatus())) {
            throw new BusinessRuleException(
                    "Seule une tontine en brouillon peut être supprimée. Clôturez-la pour la retirer de l'activité : son historique est conservé.");
        }
        if (tontines.countFinancialRecords(id) > 0) {
            throw new BusinessRuleException("Cette tontine contient déjà des données financières : elle ne peut pas être supprimée.");
        }
        String name = t.getName();
        participants.deleteByTontineId(id);
        tontines.delete(t);
        tontines.flush();
        audit.log(actor, "TONTINE_DELETED", "tontine", id, Map.of("name", name));
    }

    @Transactional
    public TontineParticipant addParticipant(UUID tontineId, UUID memberId, Integer rotationOrder) {
        Tontine t = get(tontineId);
        if (t.getStatus() == TontineStatus.CLOSED) {
            throw new BusinessRuleException("Cette tontine est clôturée.");
        }
        Member m = members.findById(memberId).orElseThrow(() -> new NotFoundException("Membre introuvable"));
        if (m.getStatus() != MemberStatus.ACTIVE) {
            throw new BusinessRuleException("Seul un membre actif peut participer à une tontine.");
        }
        if (participants.existsByTontineIdAndMemberId(tontineId, memberId)) {
            throw new ConflictException("Ce membre participe déjà à cette tontine.");
        }
        TontineParticipant p = new TontineParticipant();
        p.setTontineId(tontineId);
        p.setMemberId(memberId);
        p.setRotationOrder(rotationOrder != null ? rotationOrder : participants.maxRotationOrder(tontineId) + 1);
        return participants.saveAndFlush(p);
    }

    @Transactional
    public void addParticipants(UUID tontineId, List<UUID> memberIds) {
        if (memberIds == null || memberIds.isEmpty() || memberIds.size() > 200
                || new HashSet<>(memberIds).size() != memberIds.size()) {
            throw new BusinessRuleException("Sélection de membres invalide.");
        }
        int order = participants.maxRotationOrder(tontineId);
        for (UUID memberId : memberIds) {
            addParticipant(tontineId, memberId, ++order);
        }
    }

    /**
     * Génère les échéances des cycles suivants pour tous les participants actifs.
     * Reprend après le dernier cycle existant : peut être rappelée sans créer de doublons.
     */
    @Transactional
    public List<Installment> generateInstallments(UUID tontineId, int cycles, AuthPrincipal actor) {
        Tontine t = tontines.findByIdForUpdate(tontineId).orElseThrow(()->new NotFoundException("Tontine introuvable"));
        if (t.getStatus() == TontineStatus.CLOSED || t.getStatus() == TontineStatus.SUSPENDED) {
            throw new BusinessRuleException("Impossible de générer des échéances pour une tontine clôturée ou suspendue.");
        }
        if (t.getFrequency() == Frequency.FREE || t.getContributionAmountXof() == null) {
            throw new BusinessRuleException(
                    "Les échéances automatiques exigent une fréquence régulière et un montant de cotisation fixe.");
        }
        if (cycles < 1 || cycles > 120) {
            throw new BusinessRuleException("Le nombre de cycles doit être compris entre 1 et 120.");
        }
        int first = installments.maxCycleNo(tontineId) + 1;
        if (t.getEndDate() != null && dueDate(t.getStartDate(), t.getFrequency(), first + cycles - 2).isAfter(t.getEndDate())) {
            throw new BusinessRuleException("Les cycles demandés dépassent la date de fin de la tontine (" + t.getEndDate() + "). Réduisez leur nombre.");
        }
        List<TontineParticipant> active = participants.findByTontineIdAndStatus(tontineId, ParticipantStatus.ACTIVE);
        if (active.isEmpty()) {
            throw new BusinessRuleException("Ajoutez des participants avant de générer les échéances.");
        }
        if ((long) active.size() * cycles > MAX_GENERATED_INSTALLMENTS) {
            throw new BusinessRuleException("Trop d'échéances demandées d'un coup (maximum " + MAX_GENERATED_INSTALLMENTS + ").");
        }

        List<UUID> memberIds=active.stream().map(TontineParticipant::getMemberId).distinct().sorted(Comparator.comparing(UUID::toString)).toList();
        memberIds.forEach(memberId->lockMemberCredit(tontineId,memberId));

        List<Installment> created = new ArrayList<>();
        for (int cycle = first; cycle < first + cycles; cycle++) {
            LocalDate due = dueDate(t.getStartDate(), t.getFrequency(), cycle - 1);
            for (TontineParticipant p : active) {
                Installment i = new Installment();
                i.setTontineId(tontineId);
                i.setMemberId(p.getMemberId());
                i.setCycleNo(cycle);
                i.setDueDate(due);
                i.setAmountDueXof(t.getContributionAmountXof());
                created.add(i);
            }
        }
        if (t.getStatus() == TontineStatus.DRAFT) {
            t.setStatus(TontineStatus.ACTIVE);
        }
        List<Installment> saved=installments.saveAll(created);
        long[] applied=applyMemberCredits(tontineId,memberIds,saved);
        audit.log(actor,"INSTALLMENTS_GENERATED","tontine",tontineId,Map.of("count",saved.size(),"advanceAppliedXof",applied[0],"advanceInstallments",applied[1]));
        return saved;
    }

    /** Applique les crédits confirmés, les plus anciens d'abord, aux nouvelles échéances du même membre. */
    private long[] applyMemberCredits(UUID tontineId,List<UUID> memberIds,List<Installment> created){
        List<Payment> credits=payments.findByTontineIdAndMemberIdInAndStatusAndAllocationRecordedTrueOrderByPaidAtAsc(
                tontineId,memberIds,PaymentStatus.CONFIRMED);
        if(credits.isEmpty())return new long[]{0,0};
        Map<UUID,Long> left=new HashMap<>();
        credits.forEach(p->left.put(p.getId(),p.getAmountXof()));
        allocations.findByPaymentIdIn(credits.stream().map(Payment::getId).toList()).stream()
                .collect(java.util.stream.Collectors.groupingBy(PaymentAllocation::getPaymentId,java.util.stream.Collectors.summingLong(PaymentAllocation::getAmountXof)))
                .forEach((id,used)->left.computeIfPresent(id,(k,amount)->Math.max(0,amount-used)));
        Map<UUID,List<Payment>> byMember=credits.stream().collect(java.util.stream.Collectors.groupingBy(Payment::getMemberId));
        long applied=0, installmentCount=0;
        Map<UUID,List<Installment>> newByMember=created.stream().collect(java.util.stream.Collectors.groupingBy(Installment::getMemberId));
        for(UUID memberId:memberIds){
            List<Payment> memberCredits=byMember.getOrDefault(memberId,List.of());
            for(Installment inst:newByMember.getOrDefault(memberId,List.of()).stream().sorted(Comparator.comparingInt(Installment::getCycleNo)).toList()){
                for(Payment payment:memberCredits){
                    long available=left.getOrDefault(payment.getId(),0L);
                    if(available<=0||inst.remaining()<=0)continue;
                    long amount=Math.min(available,inst.remaining());
                    inst.applyPayment(amount);allocations.save(new PaymentAllocation(payment.getId(),inst.getId(),amount));
                    left.put(payment.getId(),available-amount);applied+=amount;installmentCount++;
                }
            }
        }
        installments.saveAll(created);
        return new long[]{applied,installmentCount};
    }

    private void lockMemberCredit(UUID tontineId,UUID memberId){
        em.createNativeQuery("select pg_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k","member-credit|"+tontineId+"|"+memberId).getSingleResult();
    }

    @Transactional(readOnly = true)
    public List<Installment> installments(UUID tontineId) {
        get(tontineId);
        return installments.findByTontineIdOrderByCycleNoAscDueDateAsc(tontineId);
    }

    /** Solde d'UNE tontine, recalculé à partir du grand livre (jamais d'un compteur stocké). */
    @Transactional(readOnly = true)
    public BalanceResponse balance(UUID tontineId) {
        get(tontineId);
        long in = ledger.sumByTontine(tontineId, Direction.IN);
        long out = ledger.sumByTontine(tontineId, Direction.OUT);
        return new BalanceResponse(tontineId, in, out, in - out);
    }

    static LocalDate dueDate(LocalDate start, Frequency f, int offset) {
        return switch (f) {
            case DAILY -> start.plusDays(offset);
            case WEEKLY -> start.plusWeeks(offset);
            case MONTHLY -> start.plusMonths(offset);   // calculé depuis la date de départ : pas de dérive (31 → 28 → 31)
            case YEARLY -> start.plusYears(offset);
            case FREE -> throw new BusinessRuleException("Fréquence libre : pas d'échéance automatique.");
        };
    }

    // ------------------------------------------------------------------ internes

    private TontineView viewOf(Tontine t) {
        return new TontineView(t,
                participants.countByTontineIdAndStatus(t.getId(), ParticipantStatus.ACTIVE),
                installments.countByTontineId(t.getId()),
                isDeletable(t));
    }

    private boolean isDeletable(Tontine t) {
        return TontineLifecycle.isDeletable(t.getStatus()) && tontines.countFinancialRecords(t.getId()) == 0;
    }

    private static void checkDates(CreateTontineRequest r) {
        if (r.endDate() != null && r.endDate().isBefore(r.startDate())) {
            throw new BusinessRuleException("La date de clôture doit suivre la date de démarrage.");
        }
    }

    private static void track(List<String> changed, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changed.add(field);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static Map<UUID, Long> toMap(List<Object[]> rows) {
        Map<UUID, Long> m = new HashMap<>();
        for (Object[] row : rows) {
            m.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return m;
    }
}
