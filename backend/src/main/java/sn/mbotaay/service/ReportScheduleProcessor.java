package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.UserStatus;
import sn.mbotaay.domain.Organization;
import sn.mbotaay.domain.ReportSchedule;
import sn.mbotaay.repo.OrganizationRepository;
import sn.mbotaay.repo.ReportScheduleRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.service.Exceptions.BusinessRuleException;
import sn.mbotaay.tenant.TenantContext;

@Service
public class ReportScheduleProcessor {
    private final ReportScheduleRepository schedules; private final UserRepository users;
    private final OrganizationRepository organizations; private final LedgerService ledger;
    private final MailService mail; private final EntityManager em;
    public ReportScheduleProcessor(ReportScheduleRepository schedules,UserRepository users,OrganizationRepository organizations,
            LedgerService ledger,MailService mail,EntityManager em) {
        this.schedules=schedules;this.users=users;this.organizations=organizations;this.ledger=ledger;this.mail=mail;this.em=em;
    }

    @Transactional
    public int processTenant() {
        UUID orgId=TenantContext.requireTenantId();
        Boolean locked=(Boolean)em.createNativeQuery("select pg_try_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k","scheduled-reports|"+orgId).getSingleResult();
        if(!Boolean.TRUE.equals(locked)) return 0;
        Instant now=Instant.now(); int sent=0;
        List<ReportSchedule> due=schedules.findByEnabledTrueAndNextRunAtLessThanEqualOrderByNextRunAtAsc(now);
        Organization org=organizations.findById(orgId).orElse(null);
        for(var schedule:due) {
            var user=users.findById(schedule.getUserId()).orElse(null);
            if(user==null || user.getStatus()!=UserStatus.ACTIVE || user.getEmail()==null || user.getEmail().isBlank()) {
                schedule.disable("Le compte destinataire est inactif ou sans adresse e-mail.");
                continue;
            }
            var period=ScheduledReportPeriod.completed(schedule.getFrequency(),LocalDate.now(ScheduledReportPeriod.ZONE));
            if(period.key().equals(schedule.getLastPeriodKey())) { schedule.markSent(now,period.key(),ScheduledReportPeriod.nextRun(schedule.getFrequency(),now)); continue; }
            try {
                Instant from=period.start().atStartOfDay(ScheduledReportPeriod.ZONE).toInstant();
                Instant to=period.end().plusDays(1).atStartOfDay(ScheduledReportPeriod.ZONE).toInstant();
                byte[] attachment; String filename; String contentType;
                switch(schedule.getFileFormat()) {
                    case "CSV" -> { attachment=ledger.exportCsv(null,null,null,null,from,to); filename="rapport-"+period.key()+".csv"; contentType="text/csv; charset=UTF-8"; }
                    case "XLSX" -> { attachment=ledger.exportExcel(null,null,null,null,from,to); filename="rapport-"+period.key()+".xlsx"; contentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; }
                    default -> { attachment=ledger.exportPdf(null,null,null,null,from,to); filename="rapport-"+period.key()+".pdf"; contentType="application/pdf"; }
                }
                String orgName=org==null?"votre association":org.getName();
                mail.sendAttachment(user.getEmail(),"Rapport financier — "+orgName+" — "+period.key(),
                        "Bonjour "+user.getFullName()+",\n\nVeuillez trouver en pièce jointe le rapport financier de "+orgName+
                        " pour la période du "+period.start()+" au "+period.end()+".\n\nMbotaay",filename,contentType,attachment);
                schedule.markSent(now,period.key(),ScheduledReportPeriod.nextRun(schedule.getFrequency(),now)); sent++;
            } catch (BusinessRuleException e) {
                schedule.retryAt(now.plus(Duration.ofHours(6)),e.getMessage());
            }
        }
        return sent;
    }
}
