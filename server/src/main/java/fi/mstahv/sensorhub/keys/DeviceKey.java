package fi.mstahv.sensorhub.keys;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * An encrypted device's keys: the one its packets verify with now, and the one
 * the newest build put in its firmware. See {@link DeviceKeys}.
 */
@Entity
@Table(name = "device_key", uniqueConstraints =
        @UniqueConstraint(name = "uk_device_key_device", columnNames = "deviceId"))
public class DeviceKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 8)
    private String deviceId;

    private byte[] currentKey;

    private byte[] pendingKey;

    /** The newest packet accepted under the current key; null before the first. */
    private Integer lastEpoch;
    private Integer lastSequence;

    @Column(nullable = false)
    private Instant updatedAt;

    /** JPA requires a default constructor. */
    protected DeviceKey() {
    }

    DeviceKey(String deviceId, Instant now) {
        this.deviceId = deviceId;
        this.updatedAt = now;
    }

    String getDeviceId() {
        return deviceId;
    }

    byte[] getCurrentKey() {
        return currentKey;
    }

    byte[] getPendingKey() {
        return pendingKey;
    }

    Integer getLastEpoch() {
        return lastEpoch;
    }

    Integer getLastSequence() {
        return lastSequence;
    }

    void setPendingKey(byte[] key, Instant now) {
        this.pendingKey = key;
        this.updatedAt = now;
    }

    /** The newest build has reported: its key is the device's now. */
    void promotePending(Instant now) {
        this.currentKey = pendingKey;
        this.pendingKey = null;
        this.lastEpoch = null;
        this.lastSequence = null;
        this.updatedAt = now;
    }

    void accepted(int epoch, int sequence) {
        this.lastEpoch = epoch;
        this.lastSequence = sequence;
    }
}
