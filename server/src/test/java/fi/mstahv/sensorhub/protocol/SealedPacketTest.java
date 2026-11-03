package fi.mstahv.sensorhub.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;

class SealedPacketTest {

    private static final byte[] KEY = HexFormat.of().parseHex("000102030405060708090a0b0c0d0e0f");
    private static final byte[] BODY = {1, 'T', '1', ' ', ' ', 1, 1, 0x08, 0x66};

    @Test
    void whatIsSealedOpensWithTheSameKey() {
        byte[] packet = SealedPacket.seal(KEY, "TEST", 0x0304, 0x0102, BODY);

        // The version 2 header was 8 bytes and held the count; this is 9 + body + tag.
        assertEquals(SealedPacket.HEADER_SIZE + BODY.length + SealedPacket.TAG_SIZE, packet.length);
        assertArrayEquals(BODY, SealedPacket.open(KEY, packet, packet.length));
    }

    @Test
    void anotherKeyOpensNothing() {
        byte[] packet = SealedPacket.seal(KEY, "TEST", 1, 1, BODY);
        byte[] other = KEY.clone();
        other[0] ^= 1;

        assertNull(SealedPacket.open(other, packet, packet.length));
    }

    @Test
    void theHeaderIsAuthenticatedToo() {
        // Moving a packet to another epoch would replay it under a fresh number.
        byte[] packet = SealedPacket.seal(KEY, "TEST", 1, 1, BODY);
        packet[6] ^= 1;

        assertNull(SealedPacket.open(KEY, packet, packet.length));
    }

    @Test
    void aChangedReadingDoesNotOpen() {
        byte[] packet = SealedPacket.seal(KEY, "TEST", 1, 1, BODY);
        packet[packet.length - 17] ^= 1;

        assertNull(SealedPacket.open(KEY, packet, packet.length));
    }

    @Test
    void theHeaderReadsWithoutTheKey() {
        byte[] packet = SealedPacket.seal(KEY, "AB", 0x0304, 0x0102, BODY);

        assertEquals(new SealedPacket.Header("AB", 0x0304, 0x0102),
                SealedPacket.header(packet, packet.length));
    }

    /*
       Sealed by Sealing.h's BearSSL path — the Pico's — compiled for a PC rather
       than the chip: device AB2C, epoch 1, sequence 1, one sensor T1 at 21.50 °C
       and 40.00 %RH, key A0 A1 ... AF. Bytes another implementation produced, so
       the two ends are checked against each other and not each against itself.
    */
    @Test
    void aPacketSealedByTheFirmwareOpensAndDecodes() {
        byte[] key = HexFormat.of().parseHex("a0a1a2a3a4a5a6a7a8a9aaabacadaeaf");
        byte[] packet = HexFormat.of().parseHex(
                "034142324300010001ae635d11a0d9d8dbe9447c65f72d4b7fa0d3d61241ab725fbfc4e7ff");

        byte[] body = SealedPacket.open(key, packet, packet.length);
        assertNotNull(body);
        DeviceMeasurement measurement = PacketDecoder.decodeBody("AB2C", 1, body, Instant.EPOCH);
        SensorMeasurement sensor = measurement.sensors().getFirst();
        assertEquals("T1", sensor.sensorId());
        assertEquals(21.5, sensor.temperature());
        assertEquals(40.0, sensor.humidity());
    }
}
