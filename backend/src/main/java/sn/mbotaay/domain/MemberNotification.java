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

@Entity @Table(name="member_notification") @Getter @NoArgsConstructor
public class MemberNotification extends TenantOwned {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="member_id",nullable=false,updatable=false) private UUID memberId;
    @Column(nullable=false,updatable=false) private String title;
    @Column(nullable=false,updatable=false) private String message;
    @Column(name="dedupe_key",updatable=false) private String dedupeKey;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt=Instant.now();
    @Column(name="read_at") private Instant readAt;
    public MemberNotification(UUID memberId,String title,String message){this.memberId=memberId;this.title=title;this.message=message;}
    public MemberNotification(UUID memberId,String title,String message,String dedupeKey){this(memberId,title,message);this.dedupeKey=dedupeKey;}
    public void markRead(){if(readAt==null)readAt=Instant.now();}
}
