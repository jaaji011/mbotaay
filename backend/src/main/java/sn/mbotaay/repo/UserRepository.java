package sn.mbotaay.repo;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.mbotaay.domain.AppUser;

public interface UserRepository extends JpaRepository<AppUser, UUID> {

    /** Ligne renvoyée par la fonction SQL auth_find_user (hors RLS, utilisée uniquement à la connexion). */
    interface LoginRow {
        UUID getId();
        UUID getOrganizationId();
        String getPasswordHash();
        String getRole();
        String getFullName();
        String getSex();
        String getStatus();
        String getOrgStatus();
        Boolean getMustChangePassword();
        Integer getTokenVersion();
        String getPhone();
        String getEmail();
    }

    @Query(value = """
            select id as "id", organization_id as "organizationId", password_hash as "passwordHash",
                   role as "role", full_name as "fullName", status as "status", org_status as "orgStatus", must_change_password as "mustChangePassword", token_version as "tokenVersion",
                   sex as "sex", null::text as "phone", :email as "email"
            from auth_find_user(:email)
            """, nativeQuery = true)
    List<LoginRow> findForLogin(@Param("email") String email);

    @Query(value = """
            select id as "id", organization_id as "organizationId", password_hash as "passwordHash",
                   role as "role", full_name as "fullName", status as "status", org_status as "orgStatus",
                   must_change_password as "mustChangePassword", token_version as "tokenVersion",
                   sex as "sex", phone as "phone", email as "email"
              from auth_find_user_by_phone(:phone)
            """, nativeQuery = true)
    List<LoginRow> findForPhoneLogin(@Param("phone") String phone);
}
