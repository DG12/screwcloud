package fi.mstahv.sensorhub.keys;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.protocol.SealedPacket;

/**
 * The keys encrypted devices seal their packets with.
 *
 * <h2>A new key for every build</h2>
 *
 * <p>Reusing a key across builds would be the easy thing and the dangerous one.
 * The ESP32 is flashed with a merged image written from address zero, and the
 * gap where its settings partition lives is erased flash in that image — so
 * every web flash sets the device's boot epoch back to zero. Under the same key
 * the new firmware would start again from nonces the old one already used,
 * which is the one thing AES-GCM cannot survive. The server cannot hand out a
 * safe starting epoch either: it knows which packets arrived, not which were
 * sent and lost.
 *
 * <p>So a build always gets a fresh key, and it waits in the pending slot. The
 * device keeps working on its current key until the new firmware's first packet
 * arrives; then the new key takes over and the old firmware stops being
 * accepted. A build that is never flashed changes nothing.
 *
 * <p>The key exists in clear in three places: this table, the firmware image
 * (deleted after download, like the WiFi password in it), and the device.
 */
@Service
public class DeviceKeys {

    private final DeviceKeyRepository keys;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    DeviceKeys(DeviceKeyRepository keys) {
        this(keys, Clock.systemUTC());
    }

    DeviceKeys(DeviceKeyRepository keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    /** A fresh key for a build to write into its firmware. Not stored until {@link #expect}. */
    public byte[] generate() {
        byte[] key = new byte[SealedPacket.KEY_SIZE];
        random.nextBytes(key);
        return key;
    }

    /**
     * Puts a built firmware's key in the pending slot, replacing any earlier
     * pending key — the newest build is the one that will be flashed. Called when
     * the build has succeeded, so that a failed one changes nothing.
     */
    @Transactional
    public void expect(String deviceId, byte[] key) {
        Instant now = clock.instant();
        DeviceKey row = keys.findByDeviceId(normalise(deviceId))
                .orElseGet(() -> keys.save(new DeviceKey(normalise(deviceId), now)));
        row.setPendingKey(key.clone(), now);
    }

    /**
     * Forgets the device's keys, as a plain build does: from now on it sends
     * plain packets, and they are accepted again.
     */
    @Transactional
    public void forget(String deviceId) {
        keys.deleteByDeviceId(normalise(deviceId));
    }

    /**
     * Whether the device seals its packets — that is, one sealed packet has
     * arrived under a key it was built with. Only then are plain packets from it
     * refused, and only then can it be raised above Open.
     */
    @Transactional(readOnly = true)
    public boolean isEncrypted(String deviceId) {
        return deviceId != null && keys.findByDeviceId(normalise(deviceId))
                .map(row -> row.getCurrentKey() != null)
                .orElse(false);
    }

    /** Whether an encrypted build is waiting for its first packet. */
    @Transactional(readOnly = true)
    public boolean awaitsFirstSealedPacket(String deviceId) {
        return deviceId != null && keys.findByDeviceId(normalise(deviceId))
                .map(row -> row.getPendingKey() != null)
                .orElse(false);
    }

    static String normalise(String deviceId) {
        return deviceId.strip().toUpperCase(Locale.ROOT);
    }
}
