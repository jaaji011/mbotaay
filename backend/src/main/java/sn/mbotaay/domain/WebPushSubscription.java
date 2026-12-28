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
@Table(name = "web_push_subscription")
@Getter
@NoArgsConstructor
public class WebPushSubscription extends TenantOwned {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "member_id", nullable = false, updatable = false) private UUID memberId;
    @Column(name = "endpoint_hash", nullable = false, length = 64) private String endpointHash;
    @Column(name = "endpoint_ciphertext", nullable = false, columnDefinition = "text") private String endpointCiphertext;
    @Column(name = "p256dh_ciphertext", nullable = false, columnDefinition = "text") private String p256dhCiphertext;
    @Column(name = "auth_secret_ciphertext", nullable = false, columnDefinition = "text") private String authSecretCiphertext;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    public WebPushSubscription(UUID memberId, String endpointHash, String endpointCiphertext,
                               String p256dhCiphertext, String authSecretCiphertext) {
        this.memberId = memberId;
        this.endpointHash = endpointHash;
        this.endpointCiphertext = endpointCiphertext;
        this.p256dhCiphertext = p256dhCiphertext;
        this.authSecretCiphertext = authSecretCiphertext;
    }

    public void rotateKeys(String endpointCiphertext, String p256dhCiphertext, String authSecretCiphertext) {
        this.endpointCiphertext = endpointCiphertext;
        this.p256dhCiphertext = p256dhCiphertext;
        this.authSecretCiphertext = authSecretCiphertext;
    }
}
