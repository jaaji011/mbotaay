package sn.mbotaay.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.MemberNotification;
import sn.mbotaay.repo.MemberNotificationRepository;

/** Canal immédiat utilisé par les rappels ; chaque événement est dédupliqué en base. */
@Component
public class InAppNotificationChannel implements NotificationChannel {
    private final MemberNotificationRepository notifications;
    public InAppNotificationChannel(MemberNotificationRepository notifications) { this.notifications = notifications; }
    @Override public Type type() { return Type.IN_APP; }

    @Override
    @Transactional
    public void deliver(NotificationMessage message) {
        if (!notifications.existsByDedupeKey(message.dedupeKey())) {
            notifications.save(new MemberNotification(message.memberId(), message.title(), message.body(), message.dedupeKey()));
        }
    }
}
