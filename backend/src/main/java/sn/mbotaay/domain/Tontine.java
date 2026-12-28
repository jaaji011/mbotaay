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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import sn.mbotaay.domain.Enums.Frequency;
import sn.mbotaay.domain.Enums.RotationMode;
import sn.mbotaay.domain.Enums.TontineStatus;
import sn.mbotaay.domain.Enums.TontineType;

@Entity
@Table(name = "tontine")
@Getter
@Setter
@NoArgsConstructor
public class Tontine extends TenantOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TontineType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Frequency frequency;

    /** FCFA. null = cotisation variable. */
    @Column(name = "contribution_amount_xof")
    private Long contributionAmountXof;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TontineStatus status = TontineStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "rotation_mode", nullable = false)
    private RotationMode rotationMode = RotationMode.MANUAL;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "penalty_rule", columnDefinition = "jsonb")
    private PenaltyRule penaltyRule;

    private String rules;
}
