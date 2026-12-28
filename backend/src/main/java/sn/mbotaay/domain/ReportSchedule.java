package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "report_schedule")
@Getter
@NoArgsConstructor
public class ReportSchedule extends TenantOwned {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "user_id", nullable = false, updatable = false) private UUID userId;
    @Column(nullable = false, length = 16) private String frequency;
    @Column(name = "file_format", nullable = false, length = 8) private String fileFormat;
    @Column(nullable = false) private boolean enabled;
    @Column(name = "next_run_at", nullable = false) private Instant nextRunAt;
    @Column(name = "last_run_at") private Instant lastRunAt;
    @Column(name = "last_period_key", length = 24) private String lastPeriodKey;
    @Column(name = "last_error", length = 500) private String lastError;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();

    public ReportSchedule(UUID userId, String frequency, String fileFormat, Instant nextRunAt) {
        this.userId = userId;
        this.frequency = frequency;
        this.fileFormat = fileFormat;
        this.nextRunAt = nextRunAt;
        this.enabled = true;
    }

    public void configure(String frequency, String fileFormat, boolean enabled, Instant nextRunAt) {
        this.frequency = frequency;
        this.fileFormat = fileFormat;
        this.enabled = enabled;
        this.nextRunAt = nextRunAt;
        this.lastError = null;
        this.updatedAt = Instant.now();
    }

    public void markSent(Instant at, String periodKey, Instant nextRunAt) {
        this.lastRunAt = at;
        this.lastPeriodKey = periodKey;
        this.lastError = null;
        this.nextRunAt = nextRunAt;
        this.updatedAt = at;
    }

    public void retryAt(Instant nextRunAt, String error) {
        this.nextRunAt = nextRunAt;
        this.lastError = error == null ? null : error.substring(0, Math.min(500, error.length()));
        this.updatedAt = Instant.now();
    }

    public void disable(String error) {
        this.enabled = false;
        this.lastError = error == null ? null : error.substring(0, Math.min(500, error.length()));
        this.updatedAt = Instant.now();
    }
}
