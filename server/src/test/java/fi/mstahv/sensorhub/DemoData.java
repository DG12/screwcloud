package fi.mstahv.sensorhub;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SensorMeasurement;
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
 * <p>Seeded only when the device has no readings yet, so a reused container is
 * not filled twice, and counters stopped while testing stay stopped. To start
 * over, delete the container.
 */
@TestConfiguration(proxyBeanMethods = false)
class DemoData {

    static final String DEVICE = "DEMO";

    private static final Logger log = LoggerFactory.getLogger(DemoData.class);
    private static final Duration HISTORY = Duration.ofDays(5);
    private static final Duration HISTORY_INTERVAL = Duration.ofMinutes(10);

    @Bean
    Generator demoGenerator(MeasurementStore measurements, HeatSumCounterStore heatSums,
                            SensorSettingsStore settings) {
        return new Generator(measurements, heatSums, settings);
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
        private static double daily(Instant at, double mean, double amplitude) {
            double dayFraction = (at.getEpochSecond() % 86_400) / 86_400.0;
            double value = mean + amplitude * Math.sin(2 * Math.PI * (dayFraction - 0.375));
            return Math.round(value * 100) / 100.0;
        }
    }
}
