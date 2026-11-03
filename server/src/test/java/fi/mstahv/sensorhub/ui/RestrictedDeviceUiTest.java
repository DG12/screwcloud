package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.Component;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.keys.PacketOpener;
import fi.mstahv.sensorhub.ownership.AccessLevel;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.SealedPacket;
import fi.mstahv.sensorhub.protocol.SensorMeasurement;
import fi.mstahv.sensorhub.store.ClientDeviceStore;
import fi.mstahv.sensorhub.store.MeasurementStore;

/**
 * A restricted device's readings, as the pages show them — or do not — to
 * whoever is looking.
 */
@UiTest
class RestrictedDeviceUiTest {

    private static final String DEVICE = "SAUN";
    private static final byte[] BODY = {1, 'T', '1', ' ', ' ', 1, 1, 0x08, 0x66};

    @Autowired
    private Accounts accounts;

    @Autowired
    private Ownership ownership;

    @Autowired
    private DeviceKeys keys;

    @Autowired
    private PacketOpener opener;

    @Autowired
    private MeasurementStore measurements;

    @Autowired
    private ClientDeviceStore clientDevices;

    private Long owner;

    @BeforeEach
    void anEncryptedDeviceOwnedBySomebody() {
        owner = accounts.reserve("sauna-owner").getId();
        accounts.link(owner, "owners-browser");
        ownership.take(DEVICE, owner);
        byte[] key = keys.generate();
        keys.expect(DEVICE, key);
        byte[] packet = SealedPacket.seal(key, DEVICE, 1, 1, BODY);
        opener.open(packet, packet.length, Instant.now());
        measurements.store(new DeviceMeasurement(DEVICE, 1, Instant.now(), List.of(
                new SensorMeasurement("RBF", 78.5, 12.0))));
    }

    @Test
    void anOpenDeviceIsShownToAnybody(@Autowired BrowserlessUIContext ui) {
        openDevice(ui, "a-strangers-browser");

        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), SensorCard.class).isPresent());
    }

    @Test
    void aLightDeviceShowsAStrangerNothingItSent(@Autowired BrowserlessUIContext ui) {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);

        openDevice(ui, "a-strangers-browser");

        String text = textOf(ui);
        assertTrue(text.contains("shown only to the accounts it is shared with"), text);
        assertFalse(text.contains("78"), "not a digit of the reading");
        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), SensorCard.class).isEmpty());
    }

    @Test
    void aLightDeviceIsShownToTheOwnersBrowserWithoutSigningIn(@Autowired BrowserlessUIContext ui) {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);

        openDevice(ui, "owners-browser");

        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), SensorCard.class).isPresent());
    }

    @Test
    void aStrongDeviceAsksTheOwnersBrowserForAPasskey(@Autowired BrowserlessUIContext ui) {
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);

        openDevice(ui, "owners-browser");

        assertTrue(textOf(ui).contains("only after signing in with a passkey"), textOf(ui));
        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), SensorCard.class).isEmpty());
    }

    @Test
    void aStrongDeviceIsShownOnceSignedIn(@Autowired BrowserlessUIContext ui) {
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);
        SignedIn.as(ui.getUI(), "sauna-owner");

        openDevice(ui, "owners-browser");

        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), SensorCard.class).isPresent());
    }

    @Test
    void theFrontPageCardOfALockedDeviceSaysWhyAndNothingMore(@Autowired BrowserlessUIContext ui) {
        clientDevices.add("owners-browser", DEVICE);
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);

        ui.navigate(DeviceListView.class);
        Browser.answerStorageWith(ui.getUI(), "owners-browser");

        DeviceLinkCard card = Slots.require((Component) ui.getCurrentView(), DeviceLinkCard.class);
        String text = card.getElement().getTextRecursively();
        assertTrue(text.contains("Sign in with a passkey"), text);
        assertFalse(text.contains("78"), text);
    }

    @Test
    void aStrangerIsSentFromTheSettingsToTheExplanation(@Autowired BrowserlessUIContext ui) {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);

        ui.navigate(DeviceSettingsView.class, DEVICE);
        Browser.answerStorageWith(ui.getUI(), "a-strangers-browser");

        assertInstanceOf(DashboardView.class, ui.getCurrentView());
    }

    @Test
    void theOwnerSeesTheAccessSettings(@Autowired BrowserlessUIContext ui) {
        SignedIn.as(ui.getUI(), "sauna-owner");

        ui.navigate(DeviceSettingsView.class, DEVICE);
        Browser.answerStorageWith(ui.getUI(), "owners-browser");

        String text = textOf(ui);
        assertTrue(text.contains("Owned by sauna-owner · encrypted"), text);
        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), DeviceOwnerPanel.class).isPresent());
    }

    @Test
    void somebodyElseSeesWhoseItIsButNotTheAccessSettings(@Autowired BrowserlessUIContext ui) {
        accounts.reserve("neighbour");
        SignedIn.as(ui.getUI(), "neighbour");

        ui.navigate(DeviceSettingsView.class, DEVICE);
        Browser.answerStorageWith(ui.getUI(), "neighbours-browser");

        assertTrue(Slots.deepFind((Component) ui.getCurrentView(), DeviceOwnerPanel.class).isEmpty());
    }

    private static void openDevice(BrowserlessUIContext ui, String browser) {
        ui.navigate(DashboardView.class, DEVICE);
        Browser.answerStorageWith(ui.getUI(), browser);
    }

    private static String textOf(BrowserlessUIContext ui) {
        return ((Component) ui.getCurrentView()).getElement().getTextRecursively();
    }
}
