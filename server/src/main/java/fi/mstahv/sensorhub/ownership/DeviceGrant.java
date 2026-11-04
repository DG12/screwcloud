package fi.mstahv.sensorhub.ownership;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A device shared with an account.
 *
 * <p>Every share is accepted the moment it is made — by username, or by an
 * invitation code redeemed — so {@code acceptedAt} is always set. The column
 * allows null because an earlier design had shares by username wait for the
 * recipient; only accepted grants count anywhere.
 */
@Entity
@Table(name = "device_grant", uniqueConstraints =
        @UniqueConstraint(name = "uk_device_grant", columnNames = {"deviceId", "accountId"}))
public class DeviceGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 8)
    private String deviceId;

    @Column(nullable = false)
    private Long accountId;

    @Column(nullable = false)
    private Instant offeredAt;

    private Instant acceptedAt;

    /** JPA requires a default constructor. */
    protected DeviceGrant() {
    }

    DeviceGrant(String deviceId, Long accountId, Instant offeredAt) {
        this.deviceId = deviceId;
        this.accountId = accountId;
        this.offeredAt = offeredAt;
    }

    public Long getId() {
        return id;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public Instant getOfferedAt() {
        return offeredAt;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public boolean isAccepted() {
        return acceptedAt != null;
    }

    void accept(Instant now) {
        this.acceptedAt = now;
    }
}
