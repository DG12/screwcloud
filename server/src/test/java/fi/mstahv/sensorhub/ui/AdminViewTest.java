package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.admin.SystemOverview.DeviceRow;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SensorMeasurement;
import fi.mstahv.sensorhub.store.MeasurementStore;

/** The administrator's page: totals, the server, every device, and releasing. */
@UiTest
class AdminViewTest {

    @Autowired
    private Accounts accounts;

    @Autowired
    private Ownership ownership;

    @Autowired
    private MeasurementStore measurements;

    @Test
    void anAdministratorSeesTheTotalsTheServerAndEveryDevice(@Autowired BrowserlessUIContext ui) {
        measurements.store(new DeviceMeasurement("ADM1", 1, Instant.now().minus(Duration.ofMinutes(2)),
                List.of(new SensorMeasurement("T1", 21.0, 40.0))));
        openAsAdministrator(ui);

        String text = textOf(ui);
        assertTrue(text.contains("readings stored"), text);
        assertTrue(text.contains("CPU, this server"), text);
        assertTrue(text.contains("Java heap in use"), text);
        assertTrue(grid(ui).getGenericDataView().getItems()
                .anyMatch(row -> row.deviceId().equals("ADM1")));
    }

    @Test
    void pickingADeviceLooksItUpForReleasing(@Autowired BrowserlessUIContext ui) {
        ownership.take("ADM2", accounts.reserve("someone").getId());
        openAsAdministrator(ui);

        Grid<DeviceRow> grid = grid(ui);
        grid.select(grid.getGenericDataView().getItems()
                .filter(row -> row.deviceId().equals("ADM2")).findFirst().orElseThrow());

        assertTrue(textOf(ui).contains("ADM2 belongs to someone"), textOf(ui));
    }

    /** Not even told the page exists: Vaadin answers a missing role with "not found". */
    @Test
    void somebodyWhoIsNotAnAdministratorDoesNotGetIn(@Autowired BrowserlessUIContext ui) {
        accounts.reserve("ordinary");
        SignedIn.as(ui.getUI(), "ordinary");

        ui.getUI().navigate("admin");

        assertFalse(ui.getCurrentView() instanceof AdminView);
    }

    private void openAsAdministrator(BrowserlessUIContext ui) {
        accounts.reserve("boss");
        SignedIn.as(ui.getUI(), "boss", "ROLE_ADMIN");
        ui.getUI().navigate("admin");
        assertInstanceOf(AdminView.class, ui.getCurrentView());
    }

    @SuppressWarnings("unchecked")
    private static Grid<DeviceRow> grid(BrowserlessUIContext ui) {
        return Slots.deepFindAll(ui.getCurrentView(), Grid.class).getFirst();
    }

    private static String textOf(BrowserlessUIContext ui) {
        return ((Component) ui.getCurrentView()).getElement().getTextRecursively();
    }
}
