package sn.mbotaay.service;

import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.Member;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.web.MeDtos.NotificationPreferences;
import sn.mbotaay.web.MeDtos.UpdateNotificationPreferences;

/** Consentements externes contrôlés uniquement par le membre concerné. */
@Service
public class MemberNotificationPreferenceService {
    private final MemberRepository members;
    private final AuditService audit;
    public MemberNotificationPreferenceService(MemberRepository members, AuditService audit) { this.members = members; this.audit = audit; }

    @Transactional(readOnly = true)
    public NotificationPreferences get(AuthPrincipal actor) {
        Member member = member(actor);
        return new NotificationPreferences(member.isSmsOptIn(), member.isWhatsappOptIn());
    }

    @Transactional
    public NotificationPreferences update(UpdateNotificationPreferences request, AuthPrincipal actor) {
        Member member = member(actor);
        boolean changed = member.isSmsOptIn() != request.smsOptIn() || member.isWhatsappOptIn() != request.whatsappOptIn();
        member.setSmsOptIn(request.smsOptIn()); member.setWhatsappOptIn(request.whatsappOptIn());
        if (changed) {
            audit.log(actor, "NOTIFICATION_PREFERENCES_UPDATED", "member", member.getId(),
                    Map.of("smsOptIn", member.isSmsOptIn(), "whatsappOptIn", member.isWhatsappOptIn()));
        }
        return new NotificationPreferences(member.isSmsOptIn(), member.isWhatsappOptIn());
    }

    private Member member(AuthPrincipal actor) {
        return members.findByUserId(actor.userId()).orElseThrow(() -> new Exceptions.NotFoundException("Fiche membre introuvable"));
    }
}
