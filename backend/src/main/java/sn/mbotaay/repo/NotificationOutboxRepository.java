package sn.mbotaay.repo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.NotificationOutbox;
import sn.mbotaay.domain.Enums.NotificationDeliveryStatus;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox,UUID> {
    boolean existsByChannelTypeAndDedupeKey(String channelType,String dedupeKey);
    List<NotificationOutbox> findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(NotificationDeliveryStatus status,Instant due);
}
