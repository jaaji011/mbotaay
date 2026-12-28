package sn.mbotaay.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emails de fin d'essai et relances de factures impayées, espacées de deux jours. */
@Service
public class SubscriptionReminderService {
    private static final Logger log=LoggerFactory.getLogger(SubscriptionReminderService.class);
    private final JdbcTemplate jdbc; private final MailService mail;
    public SubscriptionReminderService(JdbcTemplate jdbc,MailService mail){this.jdbc=jdbc;this.mail=mail;}

    @Transactional
    public int sendDueReminders(){
        if(!mail.enabled()) return 0;
        int sent=0;
        var trials=jdbc.query("""
            select s.id,s.organization_id,o.name,s.ends_at,u.email from subscription s
            join organization o on o.id=s.organization_id join app_user u on u.organization_id=o.id
            where s.status='TRIAL' and s.trial_reminder_sent_at is null and s.ends_at>now()
              and s.ends_at<=now()+interval '7 days' and u.role='ORG_ADMIN' and u.status='ACTIVE'
              and u.email is not null and u.email<>'' order by s.ends_at limit 100
            """,(rs,n)->new Trial(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getTimestamp(4).toInstant(),rs.getString(5)));
        for(var t:trials) try{
            mail.send(t.email,"Votre période d’essai Mbotaay se termine bientôt",
                    "Bonjour,\n\nLa période d’essai de l’espace « "+t.name+" » se termine le "+t.endsAt+". Choisissez un forfait depuis la rubrique Facturation pour conserver l’accès complet.\n\nMbotaay");
            jdbc.update("update subscription set trial_reminder_sent_at=now() where id=? and trial_reminder_sent_at is null",t.id); sent++;
        }catch(RuntimeException e){log.warn("Rappel d’essai non envoyé pour l’association {}",t.orgId);}

        var invoices=jdbc.query("""
            select i.id,i.organization_id,o.name,i.invoice_number,i.amount_xof,i.due_at,u.email
            from subscription_invoice i join organization o on o.id=i.organization_id
            join app_user u on u.organization_id=o.id
            where i.status='DUE' and (i.last_reminder_sent_at is null or i.last_reminder_sent_at<=now()-interval '2 days')
              and i.due_at<=now()+interval '7 days' and u.role='ORG_ADMIN' and u.status='ACTIVE'
              and u.email is not null and u.email<>'' order by i.due_at limit 100
            """,(rs,n)->new Invoice(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getLong(5),rs.getTimestamp(6).toInstant(),rs.getString(7)));
        for(var i:invoices) try{
            long days=java.time.Duration.between(Instant.now(),i.dueAt).toDays();
            String timing=days>=0?"échéance dans environ "+days+" jour(s)":"en retard de paiement";
            mail.send(i.email,"Rappel de paiement Mbotaay — facture "+i.number,
                    "Bonjour,\n\nLa facture "+i.number+" de l’espace « "+i.name+" » (« "+timing+" ») est de "+i.amount+" FCFA. Merci de procéder au paiement depuis la rubrique Facturation. Si le paiement vient d’être effectué, ignorez ce message.\n\nMbotaay");
            jdbc.update("update subscription_invoice set last_reminder_sent_at=now() where id=? and status='DUE'",i.id); sent++;
        }catch(RuntimeException e){log.warn("Rappel de facture non envoyé pour l’association {}",i.orgId);}
        return sent;
    }
    private record Trial(UUID id,UUID orgId,String name,Instant endsAt,String email){}
    private record Invoice(UUID id,UUID orgId,String name,String number,long amount,Instant dueAt,String email){}
}
