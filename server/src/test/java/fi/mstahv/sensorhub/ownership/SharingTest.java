package fi.mstahv.sensorhub.ownership;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import fi.mstahv.sensorhub.DatabaseTest;
import fi.mstahv.sensorhub.TestDatabase;
import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.keys.PacketOpener;
import fi.mstahv.sensorhub.ownership.DeviceAccess.Answer;
import fi.mstahv.sensorhub.ownership.DeviceAccess.Viewer;
import fi.mstahv.sensorhub.protocol.SealedPacket;
import fi.mstahv.sensorhub.store.AlertSubscriptionStore;
import fi.mstahv.sensorhub.store.ClientDeviceStore;
import fi.mstahv.sensorhub.store.MeasurementStore;

/**
 * Access levels, shares and handovers: who sees a device, and who decides.
 */
@DatabaseTest
@Import({TestDatabase.class, Ownership.class, DeviceAccess.class, Accounts.class,
        OneTimeCodes.class, DeviceKeys.class, PacketOpener.class, ClientDeviceStore.class,
        AlertSubscriptionStore.class, MeasurementStore.class, DeviceLists.class})
class SharingTest {

    private static final String DEVICE = "AB2C";
    private static final byte[] BODY = {1, 'T', '1', ' ', ' ', 1, 1, 0x08, 0x66};

    @Autowired
    private Ownership ownership;

    @Autowired
    private DeviceAccess access;

    @Autowired
    private Accounts accounts;

    @Autowired
    private DeviceKeys keys;

    @Autowired
    private PacketOpener opener;

    @Autowired
    private ClientDeviceStore clientDevices;

    @Autowired
    private DeviceLists lists;

    private Long owner;
    private Long friend;
    private Long stranger;

    @BeforeEach
    void anOwnedEncryptedDevice() {
        owner = accounts.reserve("owner").getId();
        friend = accounts.reserve("friend").getId();
        stranger = accounts.reserve("stranger").getId();
        accounts.link(owner, "owner-browser");
        accounts.link(friend, "friend-browser");
        accounts.link(stranger, "stranger-browser");
        ownership.take(DEVICE, owner);
        byte[] key = keys.generate();
        keys.expect(DEVICE, key);
        byte[] packet = SealedPacket.seal(key, DEVICE, 1, 1, BODY);
        opener.open(packet, packet.length, Instant.now());
    }

    @Test
    void anOpenDeviceIsForAnybody() {
        assertEquals(Answer.ALLOWED, access.check(DEVICE, Viewer.anonymous("anyone")));
        assertTrue(access.mayNotify(DEVICE, "anyone"));
    }

    @Test
    void aPlainDeviceCannotBeRestricted() {
        ownership.take("PLAN", owner);

        assertThrows(Ownership.NotEncrypted.class,
                () -> ownership.setLevel(owner, "PLAN", AccessLevel.LIGHT));
        assertEquals(AccessLevel.OPEN, ownership.levelOf("PLAN"));
    }

    @Test
    void onlyTheOwnerChangesTheLevel() {
        assertThrows(Ownership.OwnedByAnother.class,
                () -> ownership.setLevel(stranger, DEVICE, AccessLevel.LIGHT));
    }

    @Test
    void lightAdmitsTheOwnersBrowsersAndNobodyElse() {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);

        assertEquals(Answer.ALLOWED, access.check(DEVICE, Viewer.anonymous("owner-browser")));
        assertEquals(Answer.DENIED, access.check(DEVICE, Viewer.anonymous("stranger-browser")));
        assertEquals(Answer.DENIED, access.check(DEVICE, Viewer.anonymous("unknown-browser")));
        assertTrue(access.mayNotify(DEVICE, "owner-browser"));
        assertFalse(access.mayNotify(DEVICE, "stranger-browser"));
    }

    @Test
    void strongWantsAPasskeyInTheSession() {
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);

        assertEquals(Answer.SIGN_IN, access.check(DEVICE, Viewer.anonymous("owner-browser")));
        assertEquals(Answer.ALLOWED, access.check(DEVICE, new Viewer("owner-browser", owner)));
        assertEquals(Answer.DENIED, access.check(DEVICE, new Viewer("stranger-browser", stranger)));
        assertTrue(access.anonymousNotifications(DEVICE));
    }

    @Test
    void raisingTheLevelTakesTheDeviceOffBrowsersItNoLongerAdmits() {
        clientDevices.add("owner-browser", DEVICE);
        clientDevices.add("stranger-browser", DEVICE);
        clientDevices.add("unknown-browser", DEVICE);

        assertEquals(2, ownership.browsersNotAdmitted(DEVICE), "said before it is done");
        int removed = ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);

        assertEquals(2, removed);
        assertEquals(List.of("owner-browser"), clientDevices.clientsWith(DEVICE));
    }

    @Test
    void aShareByUsernameCountsAtOnce() {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);
        assertEquals(Answer.DENIED, access.check(DEVICE, Viewer.anonymous("friend-browser")));

        ownership.shareWith(owner, DEVICE, "Friend");

        assertEquals(Answer.ALLOWED, access.check(DEVICE, Viewer.anonymous("friend-browser")));
        assertEquals(Set.of(owner, friend), ownership.admittedAccounts(DEVICE));
    }

    @Test
    void aShareWithANameThatDoesNotExistSaysNothingAndDoesNothing() {
        ownership.shareWith(owner, DEVICE, "nobody-by-this-name");

        assertTrue(ownership.sharesOf(owner, DEVICE).isEmpty());
    }

    @Test
    void anInvitationCodeSharesWithWhoeverUsesItOnce() {
        String code = ownership.invite(owner, DEVICE);

        assertEquals(DEVICE, ownership.redeem(friend, code).orElseThrow().deviceId());
        assertTrue(ownership.admittedAccounts(DEVICE).contains(friend));
        assertTrue(ownership.redeem(stranger, code).isEmpty(), "works once");
    }

    @Test
    void stoppingAShareTakesTheDeviceOffTheirBrowsers() {
        ownership.setLevel(owner, DEVICE, AccessLevel.LIGHT);
        ownership.redeem(friend, ownership.invite(owner, DEVICE));
        clientDevices.add("friend-browser", DEVICE);

        ownership.withdraw(owner, DEVICE, friend);

        assertFalse(ownership.admittedAccounts(DEVICE).contains(friend));
        // Off the friend's browser; the owner's own browser keeps it.
        assertEquals(List.of("owner-browser"), clientDevices.clientsWith(DEVICE));
    }

    @Test
    void aHandoverMovesOwnershipKeepsTheLevelAndEndsTheShares() {
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);
        ownership.redeem(stranger, ownership.invite(owner, DEVICE));
        String code = ownership.startHandover(owner, DEVICE);

        var redeemed = ownership.redeem(friend, code).orElseThrow();

        assertTrue(redeemed.nowOwner());
        assertEquals(friend, ownership.ownerOf(DEVICE).orElseThrow());
        assertEquals(AccessLevel.STRONG, ownership.levelOf(DEVICE), "never open in between");
        assertEquals(Set.of(friend), ownership.admittedAccounts(DEVICE));
        assertTrue(ownership.mayBuild(DEVICE, friend));
        assertFalse(ownership.mayBuild(DEVICE, owner), "the previous owner can no longer rebuild");
    }

    @Test
    void aCancelledHandoverCodeDoesNothing() {
        String code = ownership.startHandover(owner, DEVICE);
        ownership.cancelHandover(owner, DEVICE);

        assertTrue(ownership.redeem(friend, code).isEmpty());
        assertEquals(owner, ownership.ownerOf(DEVICE).orElseThrow());
    }

    @Test
    void aNewHandoverCodeReplacesTheOldOne() {
        String first = ownership.startHandover(owner, DEVICE);
        ownership.startHandover(owner, DEVICE);

        assertTrue(ownership.redeem(friend, first).isEmpty());
    }

    @Test
    void releasingLeavesAnOpenUnownedPlainDevice() {
        ownership.setLevel(owner, DEVICE, AccessLevel.STRONG);
        ownership.redeem(friend, ownership.invite(owner, DEVICE));

        assertTrue(ownership.release(DEVICE, "admin"));

        assertTrue(ownership.ownerOf(DEVICE).isEmpty());
        assertEquals(AccessLevel.OPEN, ownership.levelOf(DEVICE));
        assertFalse(keys.isEncrypted(DEVICE));
        assertTrue(ownership.mayBuild(DEVICE, stranger), "free for whoever builds next");
    }

    // ------------------------------------------------------------------------
    // Onto the lists, without anybody having to say the identifier

    @Test
    void aShareByUsernameAppearsOnEveryBrowserOfTheRecipient() {
        accounts.link(friend, "friends-phone");

        ownership.shareWith(owner, DEVICE, "friend");

        assertEquals(List.of(DEVICE), clientDevices.devicesFor("friend-browser"));
        assertEquals(List.of(DEVICE), clientDevices.devicesFor("friends-phone"));
    }

    /** Hidden is hidden: the owner sharing again does not push it back. */
    @Test
    void sharingAgainDoesNotBringBackAHiddenDevice() {
        ownership.shareWith(owner, DEVICE, "friend");
        clientDevices.remove("friend-browser", DEVICE);

        ownership.shareWith(owner, DEVICE, "friend");

        assertTrue(clientDevices.devicesFor("friend-browser").isEmpty());
        assertTrue(ownership.admittedAccounts(DEVICE).contains(friend), "still shared, only hidden");
    }

    @Test
    void aRedeemedInvitationAppearsOnTheList() {
        String code = ownership.invite(owner, DEVICE);

        ownership.redeem(friend, code);

        assertEquals(List.of(DEVICE), clientDevices.devicesFor("friend-browser"));
    }

    @Test
    void aHandedOverDeviceAppearsOnTheNewOwnersList() {
        String code = ownership.startHandover(owner, DEVICE);

        ownership.redeem(friend, code);

        assertEquals(List.of(DEVICE), clientDevices.devicesFor("friend-browser"));
    }

    @Test
    void aBrowserJoiningTheAccountGetsItsDevicesOwnedAndShared() {
        ownership.take("OWN2", friend);
        ownership.redeem(friend, ownership.invite(owner, DEVICE));

        accounts.link(friend, "friends-new-laptop");

        assertEquals(List.of(DEVICE, "OWN2"), clientDevices.devicesFor("friends-new-laptop"));
    }

    /** Signing in again is not joining: a device taken off the list stays off. */
    @Test
    void aDeviceRemovedFromTheListStaysRemovedOnTheNextSignIn() {
        ownership.redeem(friend, ownership.invite(owner, DEVICE));
        clientDevices.remove("friend-browser", DEVICE);

        accounts.link(friend, "friend-browser");

        assertTrue(clientDevices.devicesFor("friend-browser").isEmpty());
    }

    @Test
    void somebodyElsesBrowsersGetNothing() {
        ownership.redeem(friend, ownership.invite(owner, DEVICE));

        assertTrue(clientDevices.devicesFor("stranger-browser").isEmpty());
    }

    // ------------------------------------------------------------------------
    // One list per account, whichever browser it is looked at on

    @Test
    void aDeviceAddedOnOneBrowserIsOnTheAccountsOthers() {
        accounts.link(friend, "friends-phone");

        lists.add("friend-browser", "laht");

        assertEquals(List.of("LAHT"), clientDevices.devicesFor("friends-phone"));
        assertTrue(clientDevices.devicesFor("stranger-browser").isEmpty());
    }

    @Test
    void aDeviceHiddenOnOneBrowserIsGoneFromTheOthers() {
        accounts.link(friend, "friends-phone");
        lists.add("friend-browser", "LAHT");

        lists.remove("friends-phone", "LAHT");

        assertTrue(clientDevices.devicesFor("friend-browser").isEmpty());
    }

    @Test
    void aBrowserWithoutAnAccountKeepsAListOfItsOwn() {
        lists.add("nobodys-browser", "LAHT");

        assertEquals(List.of("LAHT"), clientDevices.devicesFor("nobodys-browser"));
        assertTrue(clientDevices.devicesFor("friend-browser").isEmpty());
    }

    /**
     * Safari then Chrome, the same passkey: Chrome was already the account's,
     * but listed nothing Safari did. Recognised again, it catches up.
     */
    @Test
    void aBrowserRecognisedAgainCatchesUpWithItsSiblings() {
        accounts.link(friend, "friends-phone");
        clientDevices.add("friend-browser", "LAHT");  // as before lists were shared

        accounts.link(friend, "friends-phone");

        assertEquals(List.of("LAHT"), clientDevices.devicesFor("friends-phone"));
    }
}
