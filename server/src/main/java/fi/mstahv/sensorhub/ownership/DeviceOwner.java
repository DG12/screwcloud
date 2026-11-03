package fi.mstahv.sensorhub.ownership;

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
import jakarta.validation.constraints.NotBlank;

import fi.mstahv.sensorhub.validation.DeviceId;

/** An owned device: whose it is, and its access level. */
@Entity
@Table(name = "device_owner", uniqueConstraints =
        @UniqueConstraint(name = "uk_device_owner_device", columnNames = "deviceId"))
public class DeviceOwner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @DeviceId
    @Column(nullable = false, length = 8)
    private String deviceId;

    @Column(nullable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private AccessLevel accessLevel = AccessLevel.OPEN;

    @Column(nullable = false)
    private Instant since;

    /** JPA requires a default constructor. */
    protected DeviceOwner() {
    }

    DeviceOwner(String deviceId, Long accountId, Instant since) {
        this.deviceId = deviceId;
        this.accountId = accountId;
        this.since = since;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public AccessLevel getAccessLevel() {
        return accessLevel;
    }

    void setAccessLevel(AccessLevel accessLevel) {
        this.accessLevel = accessLevel;
    }

    public Instant getSince() {
        return since;
    }

    void handOver(Long newOwner, Instant now) {
        this.accountId = newOwner;
        this.since = now;
    }
}
