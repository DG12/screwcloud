package fi.mstahv.sensorhub.protocol;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Protocol version 3: version 2's body, sealed with AES-128-GCM.
 *
 * <pre>
 * 0      version   = 3                  ┐
 * 1..4   deviceId  4 x ASCII            │ clear, authenticated
 * 5..6   epoch     uint16               │ as associated data
 * 7..8   sequence  uint16               ┘
 * 9..    sealed:   count(1) + version 2's sensor records, unchanged
 * end    tag, 16 bytes
 * </pre>
 *
 * <p>The nonce is not sent: it is {@code deviceId ‖ epoch ‖ sequence ‖ 0000},
 * twelve bytes built from the header. Nothing about the device's key is sent
 * either — the identifier says which key to use.
 *
 * <h2>Why AES-GCM</h2>
 *
 * <p>Available everywhere this has to run without adding a library: the JDK, the
 * ESP32's mbedTLS (with the chip's AES hardware underneath) and arduino-pico's
 * BearSSL. ChaCha20-Poly1305 was the first choice in the plan and is just as
 * good; it lost on availability, not on merit. The cost on the wire is the same
 * either way: the ciphertext is exactly as long as the plaintext, so the packet
 * grows by the epoch and the tag, 18 bytes.
 *
 * <h2>The rule everything depends on</h2>
 *
 * <p>A nonce must never repeat under one key. GCM fails badly when one does — the
 * two plaintexts' XOR leaks and tags can be forged — which is why the device keeps
 * a boot epoch in flash and why every build gets a key of its own: a reflashed
 * ESP32 starts its epoch from zero again. See {@code packet-encryption.md}.
 */
public final class SealedPacket {

    public static final int VERSION = 3;
    public static final int HEADER_SIZE = 9;
    public static final int TAG_SIZE = 16;
    public static final int KEY_SIZE = 16;
    private static final int ID_SIZE = 4;
    private static final int NONCE_SIZE = 12;

    private SealedPacket() {
    }

    /** What a sealed packet says once opened. */
    public record Opened(String deviceId, int epoch, int sequence, byte[] body) {
    }

    /** The clear header, readable without the key — enough to choose the key by. */
    public record Header(String deviceId, int epoch, int sequence) {
    }

    /**
     * Reads the clear part.
     *
     * @throws IllegalArgumentException if the packet is too short to be sealed
     */
    public static Header header(byte[] data, int length) {
        if (length < HEADER_SIZE + 1 + TAG_SIZE) {
            throw new IllegalArgumentException("Sealed packet too short: " + length + " bytes");
        }
        ByteBuffer buffer = ByteBuffer.wrap(data, 0, length);
        buffer.get();
        byte[] id = new byte[ID_SIZE];
        buffer.get(id);
        int epoch = Short.toUnsignedInt(buffer.getShort());
        int sequence = Short.toUnsignedInt(buffer.getShort());
        return new Header(new String(id, StandardCharsets.US_ASCII).trim(), epoch, sequence);
    }

    /**
     * Opens a sealed packet with a key.
     *
     * @return the body — the sensor count and records — or null if the key is
     *         not the one it was sealed with, or the packet was altered on the way
     */
    public static byte[] open(byte[] key, byte[] data, int length) {
        try {
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, key, nonce(data));
            cipher.updateAAD(data, 0, HEADER_SIZE);
            return cipher.doFinal(data, HEADER_SIZE, length - HEADER_SIZE);
        } catch (AEADBadTagException wrongKeyOrTampered) {
            return null;
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("AES-GCM is part of every JDK", impossible);
        }
    }

    /**
     * Seals a body, as a device does. Used by the tests, and by the test vector
     * that the firmware checks itself against at boot.
     *
     * @param deviceId up to four ASCII characters
     * @param body the sensor count and the version 2 sensor records
     */
    public static byte[] seal(byte[] key, String deviceId, int epoch, int sequence, byte[] body) {
        byte[] packet = new byte[HEADER_SIZE + body.length + TAG_SIZE];
        packet[0] = (byte) VERSION;
        byte[] id = Arrays.copyOf(deviceId.getBytes(StandardCharsets.US_ASCII), ID_SIZE);
        for (int i = 0; i < ID_SIZE; i++) {
            packet[1 + i] = id[i] == 0 ? (byte) ' ' : id[i];
        }
        packet[5] = (byte) (epoch >> 8);
        packet[6] = (byte) epoch;
        packet[7] = (byte) (sequence >> 8);
        packet[8] = (byte) sequence;
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce(packet));
            cipher.updateAAD(packet, 0, HEADER_SIZE);
            cipher.doFinal(body, 0, body.length, packet, HEADER_SIZE);
            return packet;
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("AES-GCM is part of every JDK", impossible);
        }
    }

    /** deviceId ‖ epoch ‖ sequence ‖ four zero bytes: header bytes 1 to 8, padded. */
    static byte[] nonce(byte[] packet) {
        // copyOf pads with zeros, which are the last four bytes.
        return Arrays.copyOf(Arrays.copyOfRange(packet, 1, HEADER_SIZE), NONCE_SIZE);
    }

    private static Cipher cipher(int mode, byte[] key, byte[] nonce) throws GeneralSecurityException {
        if (key.length != KEY_SIZE) {
            throw new IllegalArgumentException("A device key is " + KEY_SIZE + " bytes");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_SIZE * 8, nonce));
        return cipher;
    }
}
