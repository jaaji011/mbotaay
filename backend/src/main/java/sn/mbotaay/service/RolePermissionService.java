package sn.mbotaay.service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.mbotaay.domain.RolePermission;
import sn.mbotaay.repo.RolePermissionRepository;
import sn.mbotaay.security.AuthPrincipal;
import sn.mbotaay.security.Permission;
import sn.mbotaay.security.PermissionResolver;
import sn.mbotaay.security.Role;
import sn.mbotaay.service.Exceptions.BusinessRuleException;

@Service
public class RolePermissionService {
    public record Config(Role role, Set<Permission> permissions) {}
    private static final List<Role> CONFIGURABLE_ROLES=List.of(Role.PRESIDENT,Role.TREASURER,Role.SECRETARY,Role.COLLECTOR);
    private final RolePermissionRepository repository;
    private final AuditService audit;
    public RolePermissionService(RolePermissionRepository repository, AuditService audit){this.repository=repository;this.audit=audit;}

    private static void requireAdmin(AuthPrincipal actor){
        if(actor.role()!=Role.ORG_ADMIN)throw new BusinessRuleException("Seule l'administratrice de l'association peut modifier ces permissions.");
    }

    @Transactional(readOnly=true)
    public List<Config> list(AuthPrincipal actor){
        requireAdmin(actor);
        return CONFIGURABLE_ROLES.stream().map(role->{
            EnumSet<Permission> effective=EnumSet.copyOf(role.permissions());
            for(RolePermission row:repository.findByRoleOrderByPermissionAsc(role)){
                if(row.isEnabled())effective.add(row.getPermission());else effective.remove(row.getPermission());
            }
            return new Config(role,effective);
        }).toList();
    }

    @Transactional
    public List<Config> save(List<Config> configs, AuthPrincipal actor){
        requireAdmin(actor);
        if(configs==null||configs.size()!=CONFIGURABLE_ROLES.size())throw new BusinessRuleException("Fournissez une configuration complète des quatre rôles.");
        Map<Role,Set<Permission>> requested=new HashMap<>();
        for(Config c:configs){
            if(c==null||!CONFIGURABLE_ROLES.contains(c.role())||c.permissions()==null||requested.put(c.role(),c.permissions())!=null)
                throw new BusinessRuleException("Rôle ou permissions invalides.");
            if(!PermissionResolver.customizable().containsAll(c.permissions()))throw new BusinessRuleException("Cette permission ne peut pas être attribuée à un rôle d'équipe.");
        }
        if(!requested.keySet().containsAll(CONFIGURABLE_ROLES))throw new BusinessRuleException("La configuration doit inclure tous les rôles d'équipe.");
        List<RolePermission> updates=new ArrayList<>();
        for(Role role:CONFIGURABLE_ROLES){
            Set<Permission> desired=requested.get(role);
            if(desired.contains(Permission.MEMBER_WRITE)&&!desired.contains(Permission.MEMBER_READ))
                throw new BusinessRuleException("La gestion des membres exige aussi le droit de les consulter.");
            if(desired.contains(Permission.TONTINE_WRITE)&&!desired.contains(Permission.TONTINE_READ))
                throw new BusinessRuleException("La gestion des tontines exige aussi le droit de les consulter.");
            if(desired.contains(Permission.PAYMENT_RECORD)&&!desired.contains(Permission.TONTINE_READ))
                throw new BusinessRuleException("La saisie des cotisations exige aussi le droit de consulter les tontines.");
            if((desired.contains(Permission.PAYOUT_MANAGE)||desired.contains(Permission.PAYOUT_VALIDATE))&&!desired.contains(Permission.TONTINE_READ))
                throw new BusinessRuleException("La gestion des distributions exige le droit de consulter les tontines.");
            if(desired.contains(Permission.PAYOUT_MANAGE)&&!desired.contains(Permission.TONTINE_WRITE))
                throw new BusinessRuleException("La planification des distributions exige le droit de modifier les tontines.");
            if(desired.contains(Permission.PAYMENT_CONFIRM)&&(!desired.contains(Permission.LEDGER_READ)||!desired.contains(Permission.TONTINE_READ)))
                throw new BusinessRuleException("Le rapprochement des paiements exige l'accès au journal et aux tontines.");
            Map<Permission,RolePermission> existing=new HashMap<>();
            repository.findByRoleOrderByPermissionAsc(role).forEach(row->existing.put(row.getPermission(),row));
            for(Permission permission:PermissionResolver.customizable()){
                boolean enabled=desired.contains(permission);
                boolean defaultEnabled=role.permissions().contains(permission);
                // Ne stocker que les différences au défaut du rôle.
                boolean override=enabled!=defaultEnabled;
                RolePermission row=existing.get(permission);
                if(override){if(row==null)row=new RolePermission(role,permission,enabled);else row.setEnabled(enabled);updates.add(row);}
                else if(row!=null){row.setEnabled(defaultEnabled);updates.add(row);}
            }
        }
        repository.saveAll(updates);
        audit.log(actor,"ROLE_PERMISSIONS_CHANGED","role_permission",null,Map.of("roles",CONFIGURABLE_ROLES.stream().map(Enum::name).toList()));
        return list(actor);
    }
}
