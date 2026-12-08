package sn.mbotaay.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.MemberNotification;
import sn.mbotaay.repo.MemberNotificationRepository;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.web.MeDtos.NotificationView;

@Service
public class MemberNotificationService {
    private final MemberRepository members;private final MemberNotificationRepository notifications;
    public MemberNotificationService(MemberRepository members,MemberNotificationRepository notifications){this.members=members;this.notifications=notifications;}
    @Transactional(readOnly=true)
    public List<NotificationView> unread(AuthPrincipal actor){
        return members.findByUserId(actor.userId()).map(m->notifications.findTop50ByMemberIdAndReadAtIsNullOrderByCreatedAtDesc(m.getId()).stream()
                .map(n->new NotificationView(n.getId(),n.getTitle(),n.getMessage(),n.getCreatedAt())).toList()).orElse(List.of());
    }
    @Transactional
    public void markRead(UUID id,AuthPrincipal actor){
        var member=members.findByUserId(actor.userId()).orElseThrow(()->new Exceptions.NotFoundException("Fiche membre introuvable"));
        MemberNotification n=notifications.findByIdAndMemberId(id,member.getId()).orElseThrow(()->new Exceptions.NotFoundException("Notification introuvable"));
        n.markRead();
    }
}
