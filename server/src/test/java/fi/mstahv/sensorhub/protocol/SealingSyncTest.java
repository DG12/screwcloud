package fi.mstahv.sensorhub.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * The firmware's sealing and the server's agree, byte for byte.
 *
 * <p>{@code Sealing.h} carries a test vector that each device checks itself
 * against at boot, refusing to send if its own crypto library disagrees. This
 * checks the same vector against {@link SealedPacket}, so the chain is closed:
 * the device agrees with the vector, the vector agrees with the server. Change
 * the layout on either side alone and one of the two notices.
 *
 * <p>The header is read out of the sketches rather than copied here, like
 * {@code ProtocolSyncTest} does with {@code Protocol.h}, and the two sketches'
 * copies must be identical.
 */
class SealingSyncTest {

    private static final Path PICO = Path.of("..", "temperature-reader", "Sealing.h");
    private static final Path ESP = Path.of("..", "esp32-reader", "Sealing.h");

    @Test
    void bothSketchesSealTheSameWay() throws IOException {
        assertEquals(Files.readString(PICO), Files.readString(ESP),
                "Sealing.h differs between temperature-reader and esp32-reader");
    }

    @Test
    void theFirmwaresTestVectorIsWhatTheServerProduces() throws IOException {
        String header = Files.readString(PICO);
        byte[] key = array(header, "SEALING_TEST_KEY");
        byte[] plain = array(header, "SEALING_TEST_PLAIN");
        byte[] expected = array(header, "SEALING_TEST_SEALED");
        int epoch = Integer.decode(constant(header, "SEALING_TEST_EPOCH"));

        String deviceId = new String(plain, 1, 4, StandardCharsets.US_ASCII);
        int sequence = ((plain[6] & 0xFF) << 8) | (plain[7] & 0xFF);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(plain[5]);
        body.write(plain, 8, plain.length - 8);

        assertArrayEquals(expected, SealedPacket.seal(key, deviceId, epoch, sequence, body.toByteArray()));
    }

    @Test
    void theSizesAgree() throws IOException {
        String header = Files.readString(PICO);
        assertEquals(SealedPacket.VERSION, Integer.decode(constant(header, "SEALED_VERSION")));
        assertEquals(SealedPacket.HEADER_SIZE, Integer.decode(constant(header, "SEALED_HEADER_SIZE")));
        assertEquals(SealedPacket.TAG_SIZE, Integer.decode(constant(header, "SEALED_TAG_SIZE")));
        assertEquals(SealedPacket.KEY_SIZE, Integer.decode(constant(header, "SEALED_KEY_SIZE")));
    }

    private static String constant(String source, String name) {
        Matcher matcher = Pattern.compile(name + "\\s*=\\s*([^;]+);").matcher(source);
        if (!matcher.find()) {
            throw new AssertionError("Sealing.h no longer declares " + name);
        }
        return matcher.group(1).strip();
    }

    private static byte[] array(String source, String name) {
        Matcher matcher = Pattern.compile(name + "\\[[^\\]]*\\]\\s*=\\s*\\{([^}]*)\\}").matcher(source);
        if (!matcher.find()) {
            throw new AssertionError("Sealing.h no longer declares " + name);
        }
        String[] parts = Arrays.stream(matcher.group(1).split(","))
                .map(String::strip).filter(part -> !part.isEmpty()).toArray(String[]::new);
        byte[] bytes = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            bytes[i] = (byte) (int) Integer.decode(parts[i]);
        }
        return bytes;
    }
}
