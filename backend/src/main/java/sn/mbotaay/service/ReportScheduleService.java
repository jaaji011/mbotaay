package sn.mbotaay.service;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.ReportSchedule;
import sn.mbotaay.repo.ReportScheduleRepository;
import sn.mbotaay.repo.UserRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

@Service
public class ReportScheduleService {
    public record ScheduleView(boolean enabled, String frequency, String fileFormat, Instant nextRunAt,
                               Instant lastRunAt, String lastError, String destination, boolean mailAvailable) {}
    public record UpdateRequest(String frequency, String fileFormat, boolean enabled) {}
    private final ReportScheduleRepository schedules;
    private final UserRepository users;
    private final MailService mail;
    public ReportScheduleService(ReportScheduleRepository schedules, UserRepository users, MailService mail) {
        this.schedules=schedules; this.users=users; this.mail=mail;
    }

    @Transactional(readOnly=true)
    public ScheduleView get(AuthPrincipal actor) {
        var user=users.findById(actor.userId()).orElseThrow(()->new BusinessRuleException("Compte introuvable."));
        var row=schedules.findByUserId(actor.userId()).orElse(null);
        return row==null ? new ScheduleView(false,"MONTHLY","PDF",null,null,null,user.getEmail(),mail.enabled())
                : new ScheduleView(row.isEnabled(),row.getFrequency(),row.getFileFormat(),row.getNextRunAt(),row.getLastRunAt(),row.getLastError(),user.getEmail(),mail.enabled());
    }

    @Transactional
    public ScheduleView update(AuthPrincipal actor, UpdateRequest request) {
        String frequency=request.frequency()==null?"":request.frequency().toUpperCase();
        String format=request.fileFormat()==null?"":request.fileFormat().toUpperCase();
        if (!java.util.Set.of("WEEKLY","MONTHLY","YEARLY").contains(frequency)) throw new BusinessRuleException("Choisissez une fréquence hebdomadaire, mensuelle ou annuelle.");
        if (!java.util.Set.of("PDF","XLSX","CSV").contains(format)) throw new BusinessRuleException("Choisissez le format PDF, Excel ou CSV.");
        var user=users.findById(actor.userId()).orElseThrow(()->new BusinessRuleException("Compte introuvable."));
        if (request.enabled() && (user.getEmail()==null || user.getEmail().isBlank())) throw new BusinessRuleException("Ajoutez une adresse e-mail à votre compte avant d'activer les rapports.");
        if (request.enabled() && !mail.enabled()) throw new BusinessRuleException("L'envoi d'e-mails n'est pas configuré sur ce serveur.");
        Instant now=Instant.now();
        var row=schedules.findByUserId(actor.userId()).orElseGet(()->new ReportSchedule(actor.userId(),frequency,format,ScheduledReportPeriod.nextRun(frequency,now)));
        row.configure(frequency,format,request.enabled(),ScheduledReportPeriod.nextRun(frequency,now));
        schedules.save(row);
        return get(actor);
    }
}
