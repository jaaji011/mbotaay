package sn.mbotaay.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.WebPushSubscription;

public interface WebPushSubscriptionRepository extends JpaRepository<WebPushSubscription, UUID> {
    List<WebPushSubscription> findAllByMemberId(UUID memberId);
    long countByMemberId(UUID memberId);
    Optional<WebPushSubscription> findByOrganizationIdAndEndpointHash(UUID organizationId, String endpointHash);
    void deleteByOrganizationIdAndMemberIdAndEndpointHash(UUID organizationId, UUID memberId, String endpointHash);
}
