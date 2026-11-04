package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import in.virit.passkeyreauth.ReauthenticationDialog;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.PasskeyCredentials;
import fi.mstahv.sensorhub.account.PasskeyUserEntities;
import fi.mstahv.sensorhub.account.UserAccount;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.keys.PacketOpener;
import fi.mstahv.sensorhub.ownership.AccessLevel;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.protocol.SealedPacket;

/**
 * Sharing a device asks for the owner's passkey again, and happens only when the
 * owner's own passkey — verified on the server, with the fingerprint or PIN
 * behind it — says yes.
 *
 * <p>The passkey is a {@link SoftwareAuthenticator}: real keys and real
 * signatures over the server's real challenge, so what is tested here is the
 * verification itself, not a stand-in for it.
 */
@UiTest
class PasskeyConfirmationUiTest {

    private static final String DEVICE = "PIHA";

    @Autowired
    private Accounts accounts;

    @Autowired
    private PasskeyCredentials credentials;

    @Autowired
    private PasskeyUserEntities userEntities;

    @Autowired
    private Ownership ownership;

    @Autowired
    private DeviceKeys keys;

    @Autowired
    private PacketOpener opener;

    @Value("${sensorhub.webauthn.allowed-origins}")
    private String origin;

    private UserAccount owner;
    private SoftwareAuthenticator ownersPhone;

    @BeforeEach
    void aDeviceAndItsOwnersPasskey() {
        owner = accounts.reserve("yard-owner");
        ownersPhone = new SoftwareAuthenticator().registerFor(owner, userEntities, credentials);
        ownership.take(DEVICE, owner.getId());
    }

    @Test
    void anInvitationIsMadeOnlyOnceThePasskeyConfirmsIt(@Autowired BrowserlessUIContext ui) {
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        assertTrue(noCodeShown(ui), "nothing before the passkey");

        confirm(ui);
        assertEquals(1, ownersPhone.answer(ui.getUI(), origin));

        assertFalse(noCodeShown(ui), "the code, once confirmed");
        assertTrue(dialogs(ui).isEmpty(), "the dialog closes");
    }

    @Test
    void cancellingTheDialogMakesNoCode(@Autowired BrowserlessUIContext ui) {
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        dialogs(ui).getFirst().getCancelButton().click();

        assertTrue(noCodeShown(ui));
        assertEquals(0, ownersPhone.answer(ui.getUI(), origin), "the passkey was never asked for");
    }

    @Test
    void closingThePasskeyPromptMakesNoCode(@Autowired BrowserlessUIContext ui) {
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        confirm(ui);
        assertEquals(1, SoftwareAuthenticator.refuse(ui.getUI()));

        assertTrue(noCodeShown(ui));
    }

    /**
     * The case the confirmation exists for: somebody else at the owner's open
     * session, answering with a passkey of their own.
     */
    @Test
    void somebodyElsesPasskeyDoesNotConfirm(@Autowired BrowserlessUIContext ui) {
        SoftwareAuthenticator strangersPhone = new SoftwareAuthenticator()
                .registerFor(accounts.reserve("stranger"), userEntities, credentials);
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        confirm(ui);
        strangersPhone.answer(ui.getUI(), origin);

        assertTrue(noCodeShown(ui));
        assertEquals("The passkey does not belong to the current user", notification(ui));
    }

    /** A key that is merely touched proves somebody is there, not who. */
    @Test
    void aPasskeyThatDidNotVerifyTheUserDoesNotConfirm(@Autowired BrowserlessUIContext ui) {
        SoftwareAuthenticator touchOnly = new SoftwareAuthenticator(false).registerFor(owner, userEntities, credentials);
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        confirm(ui);
        touchOnly.answer(ui.getUI(), origin);

        assertTrue(noCodeShown(ui));
        assertEquals("Passkey verification failed", notification(ui));
    }

    @Test
    void anAnswerSignedForAnotherSiteDoesNotConfirm(@Autowired BrowserlessUIContext ui) {
        openAsOwner(ui);

        click(ui, "Make an invitation code");
        confirm(ui);
        ownersPhone.answer(ui.getUI(), "https://phishing.example");

        assertTrue(noCodeShown(ui));
        assertEquals("Passkey verification failed", notification(ui));
    }

    @Test
    void theAccessLevelChangesOnlyOnceConfirmed(@Autowired BrowserlessUIContext ui) {
        // An encrypted device at Light, to be lowered: the direction an intruder would want.
        byte[] key = keys.generate();
        keys.expect(DEVICE, key);
        byte[] packet = SealedPacket.seal(key, DEVICE, 1, 1, new byte[]{0});
        opener.open(packet, packet.length, Instant.now());
        ownership.setLevel(owner.getId(), DEVICE, AccessLevel.LIGHT);
        openAsOwner(ui);

        @SuppressWarnings("unchecked")
        RadioButtonGroup<AccessLevel> level = Slots.deepFindAll(ui.getCurrentView(), RadioButtonGroup.class)
                .stream().filter(group -> "Who sees the readings".equals(group.getLabel()))
                .findFirst().orElseThrow();
        level.setValue(AccessLevel.OPEN);
        click(ui, "Change");
        assertEquals(AccessLevel.LIGHT, ownership.levelOf(DEVICE));

        confirm(ui);
        ownersPhone.answer(ui.getUI(), origin);

        assertEquals(AccessLevel.OPEN, ownership.levelOf(DEVICE));
    }

    private void openAsOwner(BrowserlessUIContext ui) {
        SignedIn.as(ui.getUI(), owner.getUsername());
        ui.navigate(DeviceSettingsView.class, DEVICE);
        Browser.answerStorageWith(ui.getUI(), "yard-owners-browser");
    }

    private static void click(BrowserlessUIContext ui, String caption) {
        Slots.deepFindAll(ui.getCurrentView(), Button.class).stream()
                .filter(button -> caption.equals(button.getText()))
                .findFirst().orElseThrow(() -> new AssertionError("No button " + caption))
                .click();
    }

    private static void confirm(BrowserlessUIContext ui) {
        List<ReauthenticationDialog> open = dialogs(ui);
        assertEquals(1, open.size(), "the dialog saying what is being confirmed");
        open.getFirst().getConfirmButton().click();
    }

    private static List<ReauthenticationDialog> dialogs(BrowserlessUIContext ui) {
        // An opened dialog joins the UI just before the response goes out; let that happen.
        ui.getUI().getInternals().getStateTree().runExecutionsBeforeClientResponse();
        return Slots.deepFindAll(ui.getUI(), ReauthenticationDialog.class).stream()
                .filter(ReauthenticationDialog::isOpened)
                .toList();
    }

    /** The text of the notification the failure showed. */
    private static String notification(BrowserlessUIContext ui) {
        ui.getUI().getInternals().getStateTree().runExecutionsBeforeClientResponse();
        List<Notification> shown = Slots.deepFindAll(ui.getUI(), Notification.class);
        assertEquals(1, shown.size());
        return shown.getFirst().getElement().getProperty("text");
    }

    private static boolean noCodeShown(BrowserlessUIContext ui) {
        return Slots.deepFindAll(ui.getCurrentView(), DeviceOwnerPanel.CodeText.class).isEmpty();
    }
}
