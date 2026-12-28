package sn.mbotaay.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.MemberNotification;

public interface MemberNotificationRepository extends JpaRepository<MemberNotification,UUID> {
    boolean existsByDedupeKey(String dedupeKey);
    List<MemberNotification> findTop50ByMemberIdAndReadAtIsNullOrderByCreatedAtDesc(UUID memberId);
    Optional<MemberNotification> findByIdAndMemberId(UUID id,UUID memberId);
}
