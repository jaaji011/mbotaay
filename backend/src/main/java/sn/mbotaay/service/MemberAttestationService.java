package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.PaymentStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Member;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.domain.Payment;
import sn.mbotaay.domain.PaymentAllocation;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.OrganizationRepository;
import sn.mbotaay.repo.ParticipantRepository;
import sn.mbotaay.repo.PaymentAllocationRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.NotFoundException;

/** Attestation personnelle de la situation des cotisations d'un membre. */
@Service
public class MemberAttestationService {
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final MemberRepository members;
    private final TontineRepository tontines;
    private final OrganizationRepository organizations;
    private final ParticipantRepository participants;
    private final PaymentRepository payments;
    private final InstallmentRepository installments;
    private final PaymentAllocationRepository allocations;

    public MemberAttestationService(MemberRepository members, TontineRepository tontines,
            OrganizationRepository organizations, ParticipantRepository participants, PaymentRepository payments,
            InstallmentRepository installments, PaymentAllocationRepository allocations) {
        this.members = members; this.tontines = tontines; this.organizations = organizations;
        this.participants = participants; this.payments = payments; this.installments = installments; this.allocations = allocations;
    }

    @Transactional(readOnly = true)
    public byte[] create(UUID tontineId, AuthPrincipal actor) {
        Member member = members.findByUserId(actor.userId()).orElseThrow(() -> new NotFoundException("Fiche membre introuvable"));
        if (!participants.existsByTontineIdAndMemberId(tontineId, member.getId())) {
            throw new NotFoundException("Tontine introuvable");
        }
        Tontine tontine = tontines.findById(tontineId).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
        Organization organization = organizations.findById(actor.organizationId()).orElseThrow(() -> new NotFoundException("Association introuvable"));
        List<Payment> confirmed = payments.findByMemberIdOrderByPaidAtDesc(member.getId()).stream()
                .filter(p -> p.getTontineId().equals(tontineId) && p.getStatus() == PaymentStatus.CONFIRMED).toList();
        List<Installment> dues = installments.findByTontineIdOrderByCycleNoAscDueDateAsc(tontineId).stream()
                .filter(i -> i.getMemberId().equals(member.getId()) && i.getStatus() != InstallmentStatus.CANCELLED).toList();
        long received = confirmed.stream().mapToLong(Payment::getAmountXof).sum();
        long totalDue = dues.stream().mapToLong(Installment::getAmountDueXof).sum();
        long allocated = dues.stream().mapToLong(Installment::getAmountPaidXof).sum();
        long remaining = dues.stream().mapToLong(Installment::remaining).sum();
        long paidCycles = dues.stream().filter(i -> i.getStatus() == InstallmentStatus.PAID).count();
        long partialCycles = dues.stream().filter(i -> i.getStatus() == InstallmentStatus.PARTIAL).count();
        long openCycles = dues.stream().filter(i -> i.getStatus() == InstallmentStatus.PENDING).count();
        List<UUID> allocatedPaymentIds = confirmed.stream().filter(Payment::isAllocationRecorded).map(Payment::getId).toList();
        long unappliedCredit = 0;
        if (!allocatedPaymentIds.isEmpty()) {
            long assigned = allocations.findByPaymentIdIn(allocatedPaymentIds).stream()
                    .collect(Collectors.groupingBy(PaymentAllocation::getPaymentId, Collectors.summingLong(PaymentAllocation::getAmountXof)))
                    .entrySet().stream().mapToLong(entry -> Math.min(entry.getValue(), confirmed.stream()
                            .filter(p -> p.getId().equals(entry.getKey())).mapToLong(Payment::getAmountXof).findFirst().orElse(0))).sum();
            unappliedCredit = Math.max(0, confirmed.stream().filter(Payment::isAllocationRecorded).mapToLong(Payment::getAmountXof).sum() - assigned);
        }

        LocalDate today = LocalDate.now(DAKAR);
        List<String> lines = List.of(
                "ATTESTATION DE SITUATION DES COTISATIONS",
                "Association : " + organization.getName(),
                "Tontine : " + tontine.getName(),
                "Établie le " + DATE.format(today) + " (heure de Dakar)",
                " ",
                "Nous attestons que la situation enregistrée pour le membre ci-dessous est la suivante :",
                "Membre : " + member.getFirstName() + " " + member.getLastName(),
                "Numéro de membre : " + member.getMemberNumber(),
                "Téléphone : " + member.getPhone(),
                " ",
                "Cotisations confirmées encaissées : " + money(received),
                "Montant affecté aux échéances générées : " + money(allocated),
                "Crédit confirmé non affecté : " + money(unappliedCredit),
                "Montant total des échéances générées : " + money(totalDue),
                "Solde restant sur les échéances générées : " + money(remaining),
                "Cycles soldés : " + paidCycles + " · partiels : " + partialCycles + " · à payer : " + openCycles,
                " ",
                "Cette attestation reflète les écritures confirmées et les échéances générées à la date d'émission.",
                "Établie pour servir et valoir ce que de droit.",
                " ",
                "Fait à __________________________   Le ____ / ____ / ______",
                " ",
                "Signature et cachet de l'association :",
                " ",
                "Document généré électroniquement par Mbotaay."
        );
        return PaymentReceiptService.MinimalPdf.render(lines);
    }

    private static String money(long amount) { return String.format(java.util.Locale.FRANCE, "%,d FCFA", amount).replace('\u202f', ' '); }
}
