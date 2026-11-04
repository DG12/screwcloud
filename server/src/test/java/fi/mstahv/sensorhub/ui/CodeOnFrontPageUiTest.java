package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.vaadin.browserless.BrowserlessUIContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import in.virit.passkeyreauth.ReauthenticationDialog;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.PasskeyCredentials;
import fi.mstahv.sensorhub.account.PasskeyUserEntities;
import fi.mstahv.sensorhub.account.UserAccount;
import fi.mstahv.sensorhub.ownership.Ownership;

/**
 * The front page's one field takes a code as well as a device ID: an invitation
 * or a handover lands the device on the list, after the passkey confirms it.
 */
@UiTest
class CodeOnFrontPageUiTest {

    private static final String DEVICE = "KOTA";
    private static final String FIELD = "Device ID or code";

    @Autowired
    private Accounts accounts;

    @Autowired
    private PasskeyCredentials credentials;

    @Autowired
    private PasskeyUserEntities userEntities;

    @Autowired
    private Ownership ownership;

    @Value("${sensorhub.webauthn.allowed-origins}")
    private String origin;

    private Long owner;
    private UserAccount friend;
    private SoftwareAuthenticator friendsPhone;

    @BeforeEach
    void aDeviceToShareAndAFriendWithAPasskey() {
        owner = accounts.reserve("kota-owner").getId();
        ownership.take(DEVICE, owner);
        friend = accounts.reserve("kota-friend");
        friendsPhone = new SoftwareAuthenticator().registerFor(friend, userEntities, credentials);
    }

    @Test
    void anInvitationCodeAddsTheDevice(@Autowired BrowserlessUIContext ui) {
        String code = ownership.invite(owner, DEVICE);
        openAs(ui, friend);

        // As read off the owner's screen: lower case, in groups.
        enter(ui, AccountView.group(code).toLowerCase());
        assertTrue(listedDevices(ui).isEmpty(), "nothing before the passkey");
        confirm(ui);
        assertEquals(1, friendsPhone.answer(ui.getUI(), origin));

        assertEquals(List.of(DEVICE), listedDevices(ui));
        assertTrue(ownership.admittedAccounts(DEVICE).contains(friend.getId()));
        assertEquals("", field(ui).getValue(), "ready for the next one");
    }

    @Test
    void aHandoverCodeMakesTheDeviceTheirsAndAddsIt(@Autowired BrowserlessUIContext ui) {
        String code = ownership.startHandover(owner, DEVICE);
        openAs(ui, friend);

        enter(ui, code);
        confirm(ui);
        friendsPhone.answer(ui.getUI(), origin);

        assertEquals(List.of(DEVICE), listedDevices(ui));
        assertEquals(friend.getId(), ownership.ownerOf(DEVICE).orElseThrow());
    }

    @Test
    void aCodeThatDoesNotWorkSaysSoAtTheField(@Autowired BrowserlessUIContext ui) {
        openAs(ui, friend);

        enter(ui, "ABCDEFGHJK");
        confirm(ui);
        friendsPhone.answer(ui.getUI(), origin);

        assertTrue(field(ui).isInvalid());
        assertEquals("That code does not work. It may have been used or expired.",
                field(ui).getErrorMessage());
        assertTrue(listedDevices(ui).isEmpty());
    }

    @Test
    void withoutAnAccountACodeAsksForOne(@Autowired BrowserlessUIContext ui) {
        String code = ownership.invite(owner, DEVICE);
        ui.navigate(DeviceListView.class);
        Browser.answerStorageWith(ui.getUI(), "anonymous-browser");

        enter(ui, code);

        assertTrue(field(ui).isInvalid());
        assertTrue(field(ui).getErrorMessage().startsWith("A code is for an account"));
        assertTrue(dialogs(ui).isEmpty(), "no passkey to ask for");
        assertTrue(ownership.admittedAccounts(DEVICE).equals(java.util.Set.of(owner)), "code unused");
    }

    @Test
    void aDeviceIdStillJustAddsTheDevice(@Autowired BrowserlessUIContext ui) {
        openAs(ui, friend);

        enter(ui, "laht");

        assertEquals(List.of("LAHT"), listedDevices(ui));
        assertTrue(dialogs(ui).isEmpty());
    }

    private static void openAs(BrowserlessUIContext ui, UserAccount account) {
        SignedIn.as(ui.getUI(), account.getUsername());
        ui.navigate(DeviceListView.class);
        Browser.answerStorageWith(ui.getUI(), account.getUsername() + "-browser");
    }

    private static void enter(BrowserlessUIContext ui, String value) {
        ui.findTextField().withPlaceholder(FIELD).setValue(value);
        ui.findButton().withText("Add").click();
    }

    private static com.vaadin.flow.component.textfield.TextField field(BrowserlessUIContext ui) {
        return ui.findTextField().withPlaceholder(FIELD).component();
    }

    private static void confirm(BrowserlessUIContext ui) {
        List<ReauthenticationDialog> open = dialogs(ui);
        assertEquals(1, open.size(), "the dialog saying what is being confirmed");
        open.getFirst().getConfirmButton().click();
    }

    private static List<ReauthenticationDialog> dialogs(BrowserlessUIContext ui) {
        ui.getUI().getInternals().getStateTree().runExecutionsBeforeClientResponse();
        return Slots.deepFindAll(ui.getUI(), ReauthenticationDialog.class).stream()
                .filter(ReauthenticationDialog::isOpened)
                .toList();
    }

    private static List<String> listedDevices(BrowserlessUIContext ui) {
        return ui.find(DeviceLinkCard.class).all().stream().map(Slots::titleOf).toList();
    }
}
