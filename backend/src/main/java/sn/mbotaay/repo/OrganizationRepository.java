package sn.mbotaay.repo;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.Organization;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {}
