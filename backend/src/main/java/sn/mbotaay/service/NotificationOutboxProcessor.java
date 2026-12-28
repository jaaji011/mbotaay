package sn.mbotaay.service;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Enums.NotificationDeliveryStatus;
import sn.mbotaay.domain.NotificationOutbox;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.NotificationOutboxRepository;
import sn.mbotaay.tenant.TenantContext;

/** Envoie les messages externes hors des transactions métier et réessaie les erreurs temporaires. */
@Service
public class NotificationOutboxProcessor {
    private static final int MAX_ATTEMPTS=6;
    private final NotificationOutboxRepository outbox;private final MemberRepository members;
    private final List<NotificationChannel> channels;private final EntityManager em;
    public NotificationOutboxProcessor(NotificationOutboxRepository outbox,MemberRepository members,
            List<NotificationChannel> channels,EntityManager em){this.outbox=outbox;this.members=members;this.channels=channels;this.em=em;}

    @Transactional
    public int processForCurrentTenant(){
        UUID org=TenantContext.requireTenantId();
        Boolean locked=(Boolean)em.createNativeQuery("select pg_try_advisory_xact_lock(hashtextextended(:k,0))")
                .setParameter("k","notification-outbox|"+org).getSingleResult();
        if(!Boolean.TRUE.equals(locked))return 0;
        Instant now=Instant.now();int handled=0;
        List<NotificationOutbox> pending=outbox.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(NotificationDeliveryStatus.PENDING,now);
        for(NotificationOutbox row:pending){
            if(row.getCreatedAt().plus(Duration.ofDays(7)).isBefore(now)){row.cancel("Notification expirée après 7 jours.");handled++;continue;}
            var member=members.findById(row.getMemberId()).orElse(null);
            if(member==null){row.cancel("Fiche membre introuvable.");handled++;continue;}
            boolean optedIn = switch (row.getChannelType()) {
                case "SMS" -> member.isSmsOptIn();
                case "WHATSAPP" -> member.isWhatsappOptIn();
                case "PUSH" -> channels.stream().filter(c -> c.type() == NotificationChannel.Type.PUSH)
                        .anyMatch(c -> c.availableFor(member.getId()));
                default -> false;
            };
            if(!optedIn){row.cancel("Consentement retiré avant l'envoi.");handled++;continue;}
            NotificationChannel channel=channels.stream().filter(c->c.type().name().equals(row.getChannelType())).findFirst().orElse(null);
            if(channel==null)continue;
            try{
                channel.deliver(new NotificationMessage(row.getMemberId(),row.getTitle(),row.getMessage(),row.getDedupeKey()));
                row.markSent(Instant.now());handled++;
            }catch(PermanentNotificationException e){row.fail(e.getMessage());handled++;}
            catch(RuntimeException e){int attempt=row.getAttemptCount()+1;long delay=Math.min(3600L,30L*(1L<<Math.min(attempt,7)));
                row.retry(e.getMessage(),Instant.now().plusSeconds(delay),MAX_ATTEMPTS);handled++;}
        }
        return handled;
    }
}
