package fi.mstahv.sensorhub.account;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A short code waiting to be typed on another screen, stored as its hash.
 *
 * <p>See {@link OneTimeCodes}, which is the only thing that makes or reads these.
 */
@Entity
@Table(name = "one_time_code", uniqueConstraints =
        @UniqueConstraint(name = "uk_one_time_code_hash", columnNames = "codeHash"))
public class OneTimeCode {

    /** What a code is for. Each purpose has its own lifetime and length. */
    public enum Purpose {
        /** A browser joining an account; minutes, because both are at hand. */
        LINK_BROWSER,
        /** Somebody invited to see a device. */
        SHARE,
        /** A device changing owner. */
        HANDOVER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Purpose purpose;

    /** Who issued it. */
    @Column(nullable = false)
    private Long accountId;

    /** The device a share or a handover is about; null for a browser link. */
    @Column(length = 8)
    private String deviceId;

    @Column(nullable = false, length = 64)
    private String codeHash;

    @Column(nullable = false)
    private Instant expiresAt;

    /** JPA requires a default constructor. */
    protected OneTimeCode() {
    }

    OneTimeCode(Purpose purpose, Long accountId, String deviceId, String codeHash,
                Instant expiresAt) {
        this.purpose = purpose;
        this.accountId = accountId;
        this.deviceId = deviceId;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public Purpose getPurpose() {
        return purpose;
    }

    public Long getAccountId() {
        return accountId;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
