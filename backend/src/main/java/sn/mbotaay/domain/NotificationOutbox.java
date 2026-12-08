package sn.mbotaay.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.mbotaay.domain.Enums.NotificationDeliveryStatus;

/** Durable external notification queue; contents are immutable after creation except delivery state. */
@Entity
@Table(name="notification_outbox")
@Getter @Setter @NoArgsConstructor
public class NotificationOutbox extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="member_id",nullable=false,updatable=false) private UUID memberId;
    @Column(name="channel_type",nullable=false,updatable=false) private String channelType;
    @Column(nullable=false,updatable=false) private String title;
    @Column(nullable=false,updatable=false) private String message;
    @Column(name="dedupe_key",nullable=false,updatable=false) private String dedupeKey;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private NotificationDeliveryStatus status=NotificationDeliveryStatus.PENDING;
    @Column(name="attempt_count",nullable=false) private int attemptCount;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
    @Column(name="next_attempt_at",nullable=false) private Instant nextAttemptAt=Instant.now();
    @Column(name="sent_at") private Instant sentAt;
    @Column(name="last_error",length=500) private String lastError;

    public NotificationOutbox(UUID memberId,String channelType,String title,String message,String dedupeKey) {
        this.memberId=memberId;this.channelType=channelType;this.title=title;this.message=message;this.dedupeKey=dedupeKey;
    }
    public void markSent(Instant at){status=NotificationDeliveryStatus.SENT;sentAt=at;lastError=null;}
    public void cancel(String reason){status=NotificationDeliveryStatus.CANCELLED;lastError=truncate(reason);}
    public void fail(String reason){attemptCount++;status=NotificationDeliveryStatus.FAILED;lastError=truncate(reason);}
    public void retry(String reason,Instant nextAttempt,int maxAttempts){
        attemptCount++;lastError=truncate(reason);
        if(attemptCount>=maxAttempts)status=NotificationDeliveryStatus.FAILED;
        else nextAttemptAt=nextAttempt;
    }
    private static String truncate(String value){if(value==null)return "Erreur inconnue";return value.length()>500?value.substring(0,500):value;}
}
