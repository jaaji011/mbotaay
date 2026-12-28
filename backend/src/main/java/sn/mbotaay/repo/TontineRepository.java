package sn.mbotaay.repo;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Tontine;

public interface TontineRepository extends JpaRepository<Tontine, UUID> {

    @Query("select t from Tontine t where lower(t.name) like :q order by t.name")
    List<Tontine> globalSearch(@Param("q") String query, Pageable pageable);

    List<Tontine> findByStatus(sn.mbotaay.domain.Enums.TontineStatus status);

    /** Verrou d'écriture : sérialise les versements d'une même tontine (solde vérifié sans course). */
    @Query("select t from Tontine t where t.id = :id")
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Tontine> findByIdForUpdate(@Param("id") UUID id);

    long countByStatus(TontineStatus status);

    /** Nombre d'enregistrements financiers rattachés à la tontine (échéances, paiements, grand livre, distributions). */
    @Query(value = """
            select (select count(*) from installment  where tontine_id = :id)
                 + (select count(*) from payment      where tontine_id = :id)
                 + (select count(*) from ledger_entry where tontine_id = :id)
                 + (select count(*) from payout       where tontine_id = :id)
                 + (select count(*) from expense      where tontine_id = :id)
                 + (select count(*) from loan_contract where tontine_id = :id)
            """, nativeQuery = true)
    long countFinancialRecords(@Param("id") UUID id);
}
