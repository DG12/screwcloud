package fi.mstahv.sensorhub;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.Sort;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import fi.mstahv.sensorhub.account.PasskeyRepository;
import fi.mstahv.sensorhub.account.UserAccountRepository;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.keys.PacketOpener;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SealedPacket;
import fi.mstahv.sensorhub.protocol.SensorMeasurement;
import fi.mstahv.sensorhub.store.DeviceSettingsStore;
import fi.mstahv.sensorhub.store.HeatSumCounterStore;
import fi.mstahv.sensorhub.store.MeasurementStore;
import fi.mstahv.sensorhub.store.SensorSettingsStore;

/**
 * A device to look at in development, so the UI can be tried without hardware.
 *
 * <p>Device {@value #DEVICE}, open at {@code /device/DEMO}: a meat shed and the
 * outdoors, five days of history, and three degree-day counters at different
 * stages — one past its target, one halfway, one just started — so every state a
 * counter can be in is on the card at once. A new reading arrives every minute,
 * so the card stays online and the sums keep moving.
 *
 * <p>A second device, {@value #SEALED_DEVICE}, is <em>encrypted</em>: it reports
 * through the real protocol version 3 path every minute, sealed with a key that
 * is replaced at each start the way a rebuild replaces it. It belongs to the
 * first account that signs up, so the access levels, sharing and handover in
 * its settings can be tried without building and flashing firmware. See
 * {@link SealedDevice}.
 *
 * <p>Seeded only when the device has no readings yet, so a reused container is
 * not filled twice, and counters stopped while testing stay stopped. To start
 * over, delete the container.
 */
@TestConfiguration(proxyBeanMethods = false)
class DemoData {

    static final String DEVICE = "DEMO";
    static final String SEALED_DEVICE = "SEAL";

    private static final Logger log = LoggerFactory.getLogger(DemoData.class);
    private static final Duration HISTORY = Duration.ofDays(5);
    private static final Duration HISTORY_INTERVAL = Duration.ofMinutes(10);

    @Bean
    Generator demoGenerator(MeasurementStore measurements, HeatSumCounterStore heatSums,
                            SensorSettingsStore settings) {
        return new Generator(measurements, heatSums, settings);
    }

    @Bean
    SealedDevice sealedDemoDevice(DeviceKeys keys, PacketOpener opener, MeasurementStore measurements,
                                  Ownership ownership, UserAccountRepository accounts,
                                  PasskeyRepository passkeys, DeviceSettingsStore deviceSettings) {
        return new SealedDevice(keys, opener, measurements, ownership, accounts, passkeys,
                deviceSettings);
    }

    /**
     * The encrypted demo device: what a flashed board with an encrypted build
     * would do, done in-process.
     *
     * <p>Each start gives it a new key, exactly as a rebuild does, so whatever
     * the container remembers from the previous run is replaced by the first
     * packet: the new key is promoted and the replay counter starts over. The
     * packets go through {@link PacketOpener}, as the UDP receiver's do.
     *
     * <p>Nobody owns it until somebody has signed up; then the oldest account
     * with a passkey does. A second account — another browser profile, or
     * Chrome's virtual authenticator — is somebody to share it with.
     */
    static class SealedDevice {

        private final DeviceKeys keys;
        private final PacketOpener opener;
        private final MeasurementStore measurements;
        private final Ownership ownership;
        private final UserAccountRepository accounts;
        private final PasskeyRepository passkeys;
        private final DeviceSettingsStore deviceSettings;
        private byte[] key;
        private int sequence;

        SealedDevice(DeviceKeys keys, PacketOpener opener, MeasurementStore measurements,
                     Ownership ownership, UserAccountRepository accounts, PasskeyRepository passkeys,
                     DeviceSettingsStore deviceSettings) {
            this.keys = keys;
            this.opener = opener;
            this.measurements = measurements;
            this.ownership = ownership;
            this.accounts = accounts;
            this.passkeys = passkeys;
            this.deviceSettings = deviceSettings;
        }

        @EventListener(ApplicationReadyEvent.class)
        void flash() {
            key = keys.generate();
            keys.expect(SEALED_DEVICE, key);
            if (measurements.findLatest(SEALED_DEVICE).isEmpty()) {
                deviceSettings.rename(SEALED_DEVICE, "Sauna");
                Instant now = Instant.now();
                for (Instant at = now.minus(HISTORY); at.isBefore(now); at = at.plus(HISTORY_INTERVAL)) {
                    measurements.store(new DeviceMeasurement(SEALED_DEVICE, 0, at, List.of(
                            new SensorMeasurement("SAU", Generator.daily(at, 22.0, 2.0), 45.0))));
                }
            }
            send();
            log.info("Encrypted demo device {} sends sealed packets, open /device/{}; "
                    + "the first account to sign up owns it", SEALED_DEVICE, SEALED_DEVICE);
        }

        @Scheduled(fixedRate = 1, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
        void send() {
            byte[] packet = SealedPacket.seal(key, SEALED_DEVICE, 1, ++sequence,
                    body(Generator.daily(Instant.now(), 22.0, 2.0), 45.0));
            measurements.store(opener.open(packet, packet.length, Instant.now()));
        }

        /** Often, so that the device is the new account's by the time its page is open. */
        @Scheduled(fixedDelay = 3, initialDelay = 3, timeUnit = TimeUnit.SECONDS)
        void giveToTheFirstAccount() {
            if (ownership.ownerOf(SEALED_DEVICE).isPresent()) {
                return;
            }
            accounts.findAll(Sort.by("id")).stream()
                    .filter(account -> passkeys.countByAccountId(account.getId()) > 0)
                    .findFirst()
                    .ifPresent(account -> {
                        ownership.take(SEALED_DEVICE, account.getId());
                        log.info("Encrypted demo device {} now belongs to {}", SEALED_DEVICE,
                                account.getUsername());
                    });
        }

        /** A version 2 body with one sensor: what the firmware seals. */
        private static byte[] body(double temperature, double humidity) {
            return ByteBuffer.allocate(1 + 4 + 1 + 3 + 3)
                    .put((byte) 1)
                    .put("SAU ".getBytes(StandardCharsets.US_ASCII))
                    .put((byte) 2)
                    .put((byte) 1).putShort((short) Math.round(temperature * 100))
                    .put((byte) 2).putShort((short) Math.round(humidity * 100))
                    .array();
        }
    }

    static class Generator {

        private final MeasurementStore measurements;
        private final HeatSumCounterStore heatSums;
        private final SensorSettingsStore settings;
        private int sequence;

        Generator(MeasurementStore measurements, HeatSumCounterStore heatSums,
                  SensorSettingsStore settings) {
            this.measurements = measurements;
            this.heatSums = heatSums;
            this.settings = settings;
        }

        @EventListener(ApplicationReadyEvent.class)
        void seed() {
            if (measurements.findLatest(DEVICE).isPresent()) {
                log.info("Demo device {} already has data, open /device/{}", DEVICE, DEVICE);
                return;
            }
            Instant now = Instant.now();
            for (Instant at = now.minus(HISTORY); at.isBefore(now); at = at.plus(HISTORY_INTERVAL)) {
                store(at);
            }
            settings.rename(DEVICE, "DHT", "Liiteri");
            settings.rename(DEVICE, "ULK", "Ulkona");

            // The shed averages about nine degrees, so roughly nine degree-days a day.
            heatSums.start(DEVICE, "DHT", "hirvi", 40.0, now.minus(Duration.ofDays(5)));
            heatSums.start(DEVICE, "DHT", "kinkku", 50.0, now.minus(Duration.ofDays(3)));
            heatSums.start(DEVICE, "DHT", "makkara", 30.0, now.minus(Duration.ofHours(20)));
            log.info("Seeded demo device {}, open /device/{}", DEVICE, DEVICE);
        }

        @Scheduled(fixedRate = 1, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
        void tick() {
            store(Instant.now());
        }

        private void store(Instant at) {
            measurements.store(new DeviceMeasurement(DEVICE, ++sequence, at, List.of(
                    new SensorMeasurement("DHT", daily(at, 9.0, 3.0), 78.0),
                    new SensorMeasurement("ULK", daily(at, 4.0, 5.0), 88.0))));
        }

        /** A day's swing around a mean, warmest in the afternoon. */
        static double daily(Instant at, double mean, double amplitude) {
            double dayFraction = (at.getEpochSecond() % 86_400) / 86_400.0;
            double value = mean + amplitude * Math.sin(2 * Math.PI * (dayFraction - 0.375));
            return Math.round(value * 100) / 100.0;
        }
    }
}
