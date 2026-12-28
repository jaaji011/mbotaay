package sn.mbotaay.service;

import java.util.List;
import org.springframework.stereotype.Service;
import sn.mbotaay.domain.NotificationOutbox;
import sn.mbotaay.repo.MemberRepository;
import sn.mbotaay.repo.NotificationOutboxRepository;

/** Sélectionne les adaptateurs activés ; le rappel reste indépendant du canal utilisé. */
@Service
public class NotificationDeliveryService {
    private final List<NotificationChannel> channels;
    private final MemberRepository members;
    private final NotificationOutboxRepository outbox;
    public NotificationDeliveryService(List<NotificationChannel> channels, MemberRepository members, NotificationOutboxRepository outbox) {
        this.channels = List.copyOf(channels); this.members = members; this.outbox=outbox;
    }
    public void deliver(NotificationMessage message) {
        var member = members.findById(message.memberId()).orElse(null);
        if (member == null) return;
        for (NotificationChannel channel : channels) {
            boolean permitted = switch (channel.type()) {
                case IN_APP -> true;
                case SMS -> member.isSmsOptIn();
                case WHATSAPP -> member.isWhatsappOptIn();
                case PUSH -> channels.stream().filter(c -> c.type() == NotificationChannel.Type.PUSH)
                        .anyMatch(c -> c.availableFor(member.getId()));
            };
            if (!permitted) continue;
            if (channel.type() == NotificationChannel.Type.IN_APP) channel.deliver(message);
            else if (!outbox.existsByChannelTypeAndDedupeKey(channel.type().name(),message.dedupeKey())) {
                outbox.save(new NotificationOutbox(message.memberId(),channel.type().name(),message.title(),message.body(),message.dedupeKey()));
            }
        }
    }
}
