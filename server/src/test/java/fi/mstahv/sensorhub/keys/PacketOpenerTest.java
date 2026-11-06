package fi.mstahv.sensorhub.keys;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import fi.mstahv.sensorhub.DatabaseTest;
import fi.mstahv.sensorhub.TestDatabase;
import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SealedPacket;

/**
 * What the server believes, packet by packet: the rules of {@link PacketOpener}.
 */
@DatabaseTest
@Import({TestDatabase.class, DeviceKeys.class, PacketOpener.class})
class PacketOpenerTest {

    private static final Instant NOW = Instant.parse("2026-11-03T12:00:00Z");

    /* One sensor, 21.50 °C: the sensor count and one version 2 record. */
    private static final byte[] BODY = {1, 'T', '1', ' ', ' ', 1, 1, 0x08, 0x66};

    @Autowired
    private DeviceKeys keys;

    @Autowired
    private PacketOpener opener;

    @Test
    void theFirstSealedPacketMakesTheBuildsKeyTheDevicesOwn() {
        byte[] key = keys.generate();
        keys.expect("AB2C", key);
        assertFalse(keys.isEncrypted("AB2C"), "not until it has been heard from");

        DeviceMeasurement measurement = open(SealedPacket.seal(key, "AB2C", 1, 1, BODY));

        assertEquals("AB2C", measurement.deviceId());
        assertEquals(21.5, measurement.sensors().getFirst().temperature());
        assertEquals(3, measurement.protocolVersion());
        assertTrue(measurement.sealed());
        assertTrue(keys.isEncrypted("AB2C"));
        assertFalse(keys.awaitsFirstSealedPacket("AB2C"));
    }

    @Test
    void aReplayedPacketIsRefused() {
        byte[] key = encrypted("AB2C");
        byte[] packet = SealedPacket.seal(key, "AB2C", 1, 5, BODY);
        open(packet);

        assertThrows(IllegalArgumentException.class, () -> open(packet));
    }

    @Test
    void anOlderPacketIsRefusedButANewerEpochStartsItsSequenceAgain() {
        byte[] key = encrypted("AB2C");
        open(SealedPacket.seal(key, "AB2C", 2, 100, BODY));

        assertThrows(IllegalArgumentException.class,
                () -> open(SealedPacket.seal(key, "AB2C", 2, 99, BODY)));
        assertThrows(IllegalArgumentException.class,
                () -> open(SealedPacket.seal(key, "AB2C", 1, 500, BODY)));
        // A reboot: a new epoch, and the sequence from the start.
        assertDoesNotThrow(() -> open(SealedPacket.seal(key, "AB2C", 3, 1, BODY)));
    }

    @Test
    void aPacketSealedWithAnotherKeyIsRefused() {
        encrypted("AB2C");
        byte[] forged = SealedPacket.seal(keys.generate(), "AB2C", 9, 9, BODY);

        assertThrows(IllegalArgumentException.class, () -> open(forged));
    }

    @Test
    void aSealedPacketForADeviceWithoutAKeyIsRefused() {
        byte[] packet = SealedPacket.seal(keys.generate(), "NOKY", 1, 1, BODY);

        assertThrows(IllegalArgumentException.class, () -> open(packet));
    }

    @Test
    void aSealingDeviceCannotBeImpersonatedWithAPlainPacket() {
        encrypted("AB2C");

        assertThrows(IllegalArgumentException.class, () -> open(plain("AB2C")));
    }

    @Test
    void aPlainPacketStillCountsWhileTheEncryptedBuildHasNotReported() {
        // Built, perhaps never flashed: the device out there still sends plain.
        keys.expect("AB2C", keys.generate());

        assertDoesNotThrow(() -> open(plain("AB2C")));
    }

    @Test
    void aPlainRebuildMakesPlainPacketsCountAgain() {
        encrypted("AB2C");
        keys.forget("AB2C");

        assertDoesNotThrow(() -> open(plain("AB2C")));
        assertFalse(keys.isEncrypted("AB2C"));
    }

    @Test
    void theOldFirmwareStopsCountingWhenTheNewOneReports() {
        byte[] oldKey = encrypted("AB2C");
        byte[] newKey = keys.generate();
        keys.expect("AB2C", newKey);

        // Until the new firmware speaks, the old one carries on.
        assertDoesNotThrow(() -> open(SealedPacket.seal(oldKey, "AB2C", 5, 10, BODY)));
        // The reflashed board starts its epoch from scratch, and is accepted.
        assertDoesNotThrow(() -> open(SealedPacket.seal(newKey, "AB2C", 1, 1, BODY)));
        // From then on the old key opens nothing.
        assertThrows(IllegalArgumentException.class,
                () -> open(SealedPacket.seal(oldKey, "AB2C", 5, 11, BODY)));
    }

    @Test
    void otherDevicesAreUntouched() {
        encrypted("AB2C");

        assertDoesNotThrow(() -> open(plain("ZZZZ")));
    }

    private byte[] encrypted(String deviceId) {
        byte[] key = keys.generate();
        keys.expect(deviceId, key);
        open(SealedPacket.seal(key, deviceId, 1, 1, BODY));
        return key;
    }

    private DeviceMeasurement open(byte[] packet) {
        return opener.open(packet, packet.length, NOW);
    }

    /* A version 2 packet: header, then the same record as BODY. */
    private static byte[] plain(String deviceId) {
        byte[] id = (deviceId + "    ").substring(0, 4).getBytes();
        return new byte[] {2, id[0], id[1], id[2], id[3], 1, 0, 7,
                'T', '1', ' ', ' ', 1, 1, 0x08, 0x66};
    }
}
