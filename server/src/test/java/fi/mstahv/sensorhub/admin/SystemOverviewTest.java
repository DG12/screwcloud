package fi.mstahv.sensorhub.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import fi.mstahv.sensorhub.DatabaseTest;
import fi.mstahv.sensorhub.TestDatabase;
import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.admin.SystemOverview.DeviceRow;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SensorMeasurement;
import fi.mstahv.sensorhub.store.AlertSubscriptionStore;
import fi.mstahv.sensorhub.store.ClientDeviceStore;
import fi.mstahv.sensorhub.store.MeasurementStore;

/** The administrator's totals and device list, against a real PostgreSQL. */
@DatabaseTest
@Import({TestDatabase.class, SystemOverview.class, MeasurementStore.class, Accounts.class,
        OneTimeCodes.class, Ownership.class, DeviceKeys.class, ClientDeviceStore.class,
        AlertSubscriptionStore.class})
class SystemOverviewTest {

    @Autowired
    private SystemOverview overview;

    @Autowired
    private MeasurementStore measurements;

    @Autowired
    private Accounts accounts;

    @Autowired
    private Ownership ownership;

    @Autowired
    private ClientDeviceStore clientDevices;

    private final Instant now = Instant.now();

    @Test
    void theTotalsCountWhatIsThere() {
        reading("OLD1", now.minus(Duration.ofDays(3)), 2);
        reading("NEW1", now.minus(Duration.ofMinutes(5)), 1);
        reading("NEW1", now.minus(Duration.ofMinutes(1)), 1);
        accounts.reserve("someone");

        SystemOverview.Statistics totals = overview.statistics(now);

        assertEquals(2, totals.devices());
        assertEquals(1, totals.devicesReportingToday());
        assertEquals(4, totals.samples(), "a row per sensor per packet");
        assertEquals(1, totals.accounts());
        assertTrue(totals.databaseBytes() > 0);
    }

    @Test
    void everyKnownDeviceIsListedNewestFirstNeverHeardFromLast() {
        reading("OLD1", now.minus(Duration.ofDays(3)), 1);
        reading("NEW1", now.minus(Duration.ofMinutes(1)), 1);
        Long owner = accounts.reserve("owner").getId();
        ownership.take("MINE", owner);
        clientDevices.add("a-browser", "LIST");
        clientDevices.add("a-browser", "NEW1");

        List<DeviceRow> rows = overview.devices();

        assertEquals(List.of("NEW1", "OLD1", "LIST", "MINE"),
                rows.stream().map(DeviceRow::deviceId).toList());
        DeviceRow mine = rows.get(3);
        assertEquals("owner", mine.owner());
        assertEquals("OPEN", mine.accessLevel());
        assertFalse(mine.encrypted());
        assertNull(mine.lastReading());
        assertEquals(1, rows.getFirst().browsers());
        assertEquals(1, rows.getFirst().samples());
    }

    @Test
    void theServerReportsItsOwnMemoryAndProcessors() {
        SystemOverview.Server server = overview.server();

        assertTrue(server.heapUsed() > 0);
        assertTrue(server.heapMax() >= server.heapUsed());
        assertTrue(server.processors() >= 1);
        assertTrue(server.uptime().toMillis() > 0);
    }

    private void reading(String deviceId, Instant at, int sensors) {
        List<SensorMeasurement> values = new ArrayList<>();
        for (int i = 0; i < sensors; i++) {
            values.add(new SensorMeasurement("S" + i, 20.0, 50.0));
        }
        measurements.store(new DeviceMeasurement(deviceId, 1, at, values));
    }
}
