package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.InstallmentStatus;

/** Échéance de cotisation d'un membre pour un cycle d'une tontine. */
@Entity
@Table(name = "installment")
@Getter
@Setter
@NoArgsConstructor
public class Installment extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tontine_id", nullable = false, updatable = false)
    private UUID tontineId;

    @Column(name = "member_id", nullable = false, updatable = false)
    private UUID memberId;

    @Column(name = "cycle_no", nullable = false, updatable = false)
    private int cycleNo;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "amount_due_xof", nullable = false)
    private long amountDueXof;

    @Column(name = "amount_paid_xof", nullable = false)
    private long amountPaidXof;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InstallmentStatus status = InstallmentStatus.PENDING;

    public long remaining() {
        return amountDueXof - amountPaidXof;
    }

    public void applyPayment(long amount) {
        amountPaidXof += amount;
        refreshStatus();
    }

    public void undoPayment(long amount) {
        amountPaidXof -= amount;
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == InstallmentStatus.CANCELLED) {
            return;
        }
        if (amountPaidXof <= 0) {
            status = InstallmentStatus.PENDING;
        } else if (amountPaidXof >= amountDueXof) {
            status = InstallmentStatus.PAID;
        } else {
            status = InstallmentStatus.PARTIAL;
        }
    }
}
