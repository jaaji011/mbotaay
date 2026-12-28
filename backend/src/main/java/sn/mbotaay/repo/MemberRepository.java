package sn.mbotaay.repo;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import sn.mbotaay.domain.Enums.MemberStatus;
import sn.mbotaay.domain.Member;

public interface MemberRepository extends JpaRepository<Member, UUID>, JpaSpecificationExecutor<Member> {

    @Query("select m from Member m where m.status <> :archived and ("
            + "lower(m.firstName) like :q or lower(m.lastName) like :q or lower(concat(m.firstName,' ',m.lastName)) like :q "
            + "or lower(m.memberNumber) like :q or m.phone like :q) order by m.lastName,m.firstName")
    List<Member> globalSearch(@org.springframework.data.repository.query.Param("q") String query,
                              @org.springframework.data.repository.query.Param("archived") MemberStatus archived, Pageable pageable);

    long countByStatus(MemberStatus status);

    java.util.Optional<Member> findByUserId(UUID userId);

    List<Member> findByUserIdIn(Collection<UUID> userIds);

    List<Member> findByPhoneIn(Collection<String> phones);

    /** Plus grand numéro de membre existant (M0042 → 42) dans l'association courante (filtré par la RLS). */
    @Query(value = "select coalesce(max(cast(substring(member_number from 2) as integer)), 0) "
            + "from member where member_number ~ '^M[0-9]+$'", nativeQuery = true)
    Integer maxMemberNumber();

    @Query("select distinct m.category from Member m where m.category is not null and m.category <> '' order by m.category")
    List<String> categories();

    @Query("select m.status, count(m) from Member m group by m.status")
    List<Object[]> countGroupedByStatus();
}
