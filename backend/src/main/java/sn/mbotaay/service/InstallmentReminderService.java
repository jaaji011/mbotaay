package sn.mbotaay.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.InstallmentStatus;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Installment;
import sn.mbotaay.domain.Tontine;
import sn.mbotaay.repo.InstallmentRepository;
import sn.mbotaay.repo.TontineRepository;

/** Rappels in-app uniques pour les échéances proches ou échues. */
@Service
public class InstallmentReminderService {
    private static final Set<InstallmentStatus> OPEN = Set.of(InstallmentStatus.PENDING, InstallmentStatus.PARTIAL);
    private final TontineRepository tontines;
    private final InstallmentRepository installments;
    private final NotificationDeliveryService delivery;
    private final EntityManager em;

    public InstallmentReminderService(TontineRepository tontines, InstallmentRepository installments,
                                      NotificationDeliveryService delivery, EntityManager em) {
        this.tontines = tontines; this.installments = installments; this.delivery = delivery; this.em = em;
    }

    @Transactional
    public int remindForCurrentTenant(LocalDate today) {
        UUID organizationId = sn.mbotaay.tenant.TenantContext.requireTenantId();
        Boolean locked = (Boolean) em.createNativeQuery("select pg_try_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k", "installment-reminders|" + organizationId).getSingleResult();
        if (!Boolean.TRUE.equals(locked)) return 0;
        int sent = 0;
        for (Tontine tontine : tontines.findByStatus(TontineStatus.ACTIVE)) {
            List<Installment> candidates = installments.findByTontineIdAndDueDateLessThanEqualAndStatusInOrderByDueDateAsc(
                    tontine.getId(), today.plusDays(3), OPEN);
            for (Installment installment : candidates) {
                boolean overdue = installment.getDueDate().isBefore(today);
                long days = ChronoUnit.DAYS.between(today, installment.getDueDate());
                String key = "installment:" + installment.getId() + (overdue ? ":overdue" : ":upcoming");
                String title = overdue ? "Cotisation en retard" : "Échéance de cotisation à venir";
                String when = overdue ? "Échue depuis " + Math.abs(days) + " jour(s)" : days == 0 ? "Échéance aujourd'hui" : "Échéance dans " + days + " jour(s)";
                String body = tontine.getName() + " · cycle " + installment.getCycleNo() + " · " + when
                        + " · reste à payer : " + money(installment.remaining()) + ".";
                delivery.deliver(new NotificationMessage(installment.getMemberId(), title, body, key));
                sent++;
            }
        }
        return sent;
    }

    private static String money(long amount) { return String.format(java.util.Locale.FRANCE, "%,d FCFA", amount).replace('\u202f', ' '); }
}
