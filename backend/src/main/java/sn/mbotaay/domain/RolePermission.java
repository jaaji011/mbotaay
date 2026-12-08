package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.security.Permission;
import sn.mbotaay.security.Role;

@Entity
@Table(name="role_permission", uniqueConstraints=@UniqueConstraint(columnNames={"organization_id","role","permission"}))
@Getter @Setter @NoArgsConstructor
public class RolePermission extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID)
    private java.util.UUID id;
    @Enumerated(EnumType.STRING) @Column(nullable=false)
    private Role role;
    @Enumerated(EnumType.STRING) @Column(nullable=false)
    private Permission permission;
    @Column(nullable=false)
    private boolean enabled;
    @Column(name="created_at",nullable=false,updatable=false)
    private Instant createdAt=Instant.now();

    public RolePermission(Role role, Permission permission, boolean enabled) {
        this.role=role; this.permission=permission; this.enabled=enabled;
    }
}
