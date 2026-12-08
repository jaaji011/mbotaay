package sn.mbotaay.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import sn.mbotaay.repo.PaymentAllocationRepository;
import sn.mbotaay.repo.PaymentRepository;
import sn.mbotaay.repo.TontineRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.service.Exceptions.NotFoundException;

@Service
public class PaymentReceiptService {
    private static final ZoneId DAKAR = ZoneId.of("Africa/Dakar");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm").withZone(DAKAR);

    private final PaymentRepository payments;
    private final MemberRepository members;
    private final TontineRepository tontines;
    private final OrganizationRepository organizations;
    private final PaymentAllocationRepository allocations;
    private final InstallmentRepository installments;

    public PaymentReceiptService(PaymentRepository payments, MemberRepository members, TontineRepository tontines,
            OrganizationRepository organizations, PaymentAllocationRepository allocations, InstallmentRepository installments) {
        this.payments = payments;
        this.members = members;
        this.tontines = tontines;
        this.organizations = organizations;
        this.allocations = allocations;
        this.installments = installments;
    }

    @Transactional(readOnly = true)
    public byte[] create(UUID paymentId, AuthPrincipal actor) {
        Payment payment = payments.findById(paymentId).orElseThrow(() -> new NotFoundException("Paiement introuvable"));
        if (payment.getStatus() != PaymentStatus.CONFIRMED && payment.getStatus() != PaymentStatus.REVERSED) {
            throw new BusinessRuleException("Le reçu PDF est disponible après confirmation du paiement.");
        }

        Member member = members.findById(payment.getMemberId()).orElseThrow(() -> new NotFoundException("Membre introuvable"));
        if (actor.role() == Role.MEMBER) {
            Member linked = members.findByUserId(actor.userId()).orElseThrow(() -> new NotFoundException("Fiche membre introuvable"));
            if (!linked.getId().equals(member.getId())) throw new NotFoundException("Paiement introuvable");
        }
        Tontine tontine = tontines.findById(payment.getTontineId()).orElseThrow(() -> new NotFoundException("Tontine introuvable"));
        Organization organization = organizations.findById(actor.organizationId())
                .orElseThrow(() -> new NotFoundException("Association introuvable"));

        List<PaymentAllocation> parts = allocations.findByPaymentId(payment.getId());
        List<String> cycles = new ArrayList<>();
        if (parts.isEmpty()) {
            Installment target = installments.findById(payment.getInstallmentId()).orElse(null);
            if (target != null) cycles.add("Cycle " + target.getCycleNo() + " : " + money(payment.getAmountXof()));
        } else {
            Map<UUID, Installment> byId = installments.findAllById(parts.stream().map(PaymentAllocation::getInstallmentId).toList())
                    .stream().collect(java.util.stream.Collectors.toMap(Installment::getId, i -> i));
            parts.forEach(part -> {
                Installment installment = byId.get(part.getInstallmentId());
                if (installment != null) cycles.add("Cycle " + installment.getCycleNo() + " : " + money(part.getAmountXof()));
            });
        }
        long unapplied = payment.isAllocationRecorded()
                ? Math.max(0, payment.getAmountXof() - allocations.sumByPaymentId(payment.getId())) : 0;

        List<String> lines = new ArrayList<>();
        lines.add("REÇU DE COTISATION");
        lines.add("Association : " + organization.getName());
        if (organization.getAddress() != null && !organization.getAddress().isBlank()) lines.add("Adresse : " + organization.getAddress());
        if (organization.getPhone() != null && !organization.getPhone().isBlank()) lines.add("Téléphone association : " + organization.getPhone());
        lines.add("Numéro du reçu : " + (payment.getReceiptNumber() == null ? "—" : payment.getReceiptNumber()));
        lines.add("Émis le : " + DATE.format(payment.getPaidAt()));
        lines.add("Statut : " + (payment.getStatus() == PaymentStatus.REVERSED ? "CONTREPASSÉ — reçu conservé" : "CONFIRMÉ"));
        lines.add(" ");
        lines.add("Membre : " + member.getFirstName() + " " + member.getLastName() + " (" + member.getMemberNumber() + ")");
        lines.add("Téléphone : " + member.getPhone());
        lines.add("Tontine : " + tontine.getName());
        lines.add("Moyen de paiement : " + method(payment));
        if (payment.getProviderRef() != null && !payment.getProviderRef().isBlank()) lines.add("Référence opérateur : " + payment.getProviderRef());
        lines.add("Montant encaissé : " + money(payment.getAmountXof()));
        lines.add("Affectation :");
        if (cycles.isEmpty()) lines.add("  Aucune échéance affectée");
        else cycles.forEach(cycle -> lines.add("  " + cycle));
        if (unapplied > 0) lines.add("Crédit conservé pour les prochains cycles : " + money(unapplied));
        lines.add(" ");
        lines.add("Document généré électroniquement par Mbotaay.");
        lines.add("En cas de contrepassation, le reçu original reste conservé à titre d'historique.");
        return MinimalPdf.render(lines);
    }

    private static String method(Payment payment) {
        return switch (payment.getMethod()) {
            case CASH -> "Espèces";
            case WAVE -> "Wave";
            case ORANGE_MONEY -> "Orange Money";
            case FREE_MONEY -> "Free Money";
        };
    }

    private static String money(long value) {
        return String.format(java.util.Locale.FRANCE, "%,d FCFA", value).replace('\u202f', ' ');
    }

    /** Générateur d'une page A4 utilisant les polices PDF standard, sans dépendance externe. */
    static final class MinimalPdf {
        static byte[] render(List<String> lines) {
            try {
                StringBuilder stream = new StringBuilder("BT\n/F1 11 Tf\n50 790 Td\n15 TL\n");
                for (int i = 0; i < lines.size(); i++) {
                    if (i == 0) stream.append("/F1 18 Tf\n");
                    if (i == 1) stream.append("/F1 11 Tf\n");
                    stream.append('(').append(pdfString(lines.get(i))).append(") Tj\nT*\n");
                }
                stream.append("ET\n");
                byte[] content = stream.toString().getBytes(StandardCharsets.ISO_8859_1);
                List<byte[]> objects = List.of(
                        bytes("<< /Type /Catalog /Pages 2 0 R >>"),
                        bytes("<< /Type /Pages /Kids [3 0 R] /Count 1 >>"),
                        bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>"),
                        bytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"),
                        concat(bytes("<< /Length " + content.length + " >>\nstream\n"), content, bytes("endstream")));

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                out.write(bytes("%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n"));
                List<Integer> offsets = new ArrayList<>();
                for (int i = 0; i < objects.size(); i++) {
                    offsets.add(out.size());
                    out.write(bytes((i + 1) + " 0 obj\n")); out.write(objects.get(i)); out.write(bytes("\nendobj\n"));
                }
                int xref = out.size();
                out.write(bytes("xref\n0 " + (objects.size() + 1) + "\n0000000000 65535 f \n"));
                for (int offset : offsets) out.write(bytes(String.format(java.util.Locale.ROOT, "%010d 00000 n \n", offset)));
                out.write(bytes("trailer\n<< /Size " + (objects.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n"));
                return out.toByteArray();
            } catch (IOException e) {
                throw new IllegalStateException("Impossible de générer le reçu PDF.", e);
            }
        }

        private static String pdfString(String value) {
            byte[] input = value.getBytes(StandardCharsets.ISO_8859_1);
            StringBuilder encoded = new StringBuilder();
            for (byte item : input) {
                int b = item & 0xff;
                if (b == '(' || b == ')' || b == '\\') encoded.append('\\').append((char) b);
                else if (b < 32 || b > 126) encoded.append('\\').append(String.format(java.util.Locale.ROOT, "%03o", b));
                else encoded.append((char) b);
            }
            return encoded.toString();
        }

        private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.ISO_8859_1); }
        private static byte[] concat(byte[]... arrays) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (byte[] array : arrays) try { out.write(array); } catch (IOException e) { throw new IllegalStateException(e); }
            return out.toByteArray();
        }
    }
}
