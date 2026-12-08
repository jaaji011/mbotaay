package sn.mbotaay.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.mbotaay.domain.RolePermission;
import sn.mbotaay.security.Role;

public interface RolePermissionRepository extends JpaRepository<RolePermission, java.util.UUID> {
    List<RolePermission> findByRoleOrderByPermissionAsc(Role role);
    Optional<RolePermission> findByRoleAndPermission(Role role, sn.mbotaay.security.Permission permission);
}
