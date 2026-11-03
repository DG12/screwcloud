package fi.mstahv.sensorhub.ownership;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import fi.mstahv.sensorhub.DatabaseTest;
import fi.mstahv.sensorhub.TestDatabase;
import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.firmware.DeviceIdSuggester;
import fi.mstahv.sensorhub.store.MeasurementStore;

/**
 * An owned identifier is its owner's to build for; an unowned one is anybody's,
 * as every identifier was before accounts.
 */
@DatabaseTest
@Import({TestDatabase.class, Ownership.class, Accounts.class, OneTimeCodes.class,
        DeviceIdSuggester.class, MeasurementStore.class, fi.mstahv.sensorhub.keys.DeviceKeys.class,
        fi.mstahv.sensorhub.store.ClientDeviceStore.class,
        fi.mstahv.sensorhub.store.AlertSubscriptionStore.class})
class OwnershipTest {

    @Autowired
    private Ownership ownership;

    @Autowired
    private Accounts accounts;

    @Autowired
    private DeviceIdSuggester builds;

    @Test
    void anUnownedIdentifierIsAnybodysToBuildFor() {
        assertTrue(ownership.mayBuild("AB2C", null));
        assertTrue(ownership.mayBuild("AB2C", 12345L));
        assertEquals(AccessLevel.OPEN, ownership.levelOf("AB2C"));
    }

    @Test
    void anOwnedIdentifierIsOnlyItsOwnersToBuildFor() {
        Long owner = accounts.reserve("owner").getId();
        Long stranger = accounts.reserve("stranger").getId();
        ownership.take("ab2c", owner);

        assertTrue(ownership.mayBuild("AB2C", owner));
        assertFalse(ownership.mayBuild("AB2C", stranger));
        assertFalse(ownership.mayBuild("AB2C", null), "nor anonymously");
    }

    @Test
    void takingSomebodyElsesIdentifierIsRefused() {
        Long owner = accounts.reserve("owner").getId();
        Long stranger = accounts.reserve("stranger").getId();
        ownership.take("AB2C", owner);

        assertThrows(Ownership.OwnedByAnother.class, () -> ownership.take("AB2C", stranger));
        assertEquals(owner, ownership.ownerOf("AB2C").orElseThrow());
    }

    @Test
    void takingYourOwnAgainChangesNothing() {
        Long owner = accounts.reserve("owner").getId();
        ownership.take("AB2C", owner);
        ownership.take("AB2C", owner);

        assertEquals(1, ownership.ownedBy(owner).size());
    }

    @Test
    void devicesYourBrowsersBuiltCanBeClaimed() {
        Long account = accounts.reserve("owner").getId();
        accounts.link(account, "my-browser");
        builds.reserve("MINE", "my-browser");
        builds.reserve("THEM", "their-browser");

        assertEquals(List.of("MINE"), ownership.claimable(account));
        assertTrue(ownership.claim(account, "mine"));
        assertEquals(account, ownership.ownerOf("MINE").orElseThrow());
        assertTrue(ownership.claimable(account).isEmpty(), "claimed is no longer claimable");
    }

    @Test
    void aDeviceSomebodyElseBuiltCannotBeClaimed() {
        Long account = accounts.reserve("owner").getId();
        accounts.link(account, "my-browser");
        builds.reserve("THEM", "their-browser");

        assertFalse(ownership.claim(account, "THEM"));
        assertTrue(ownership.ownerOf("THEM").isEmpty());
    }

    @Test
    void anOwnedDeviceIsNotClaimableEvenIfYourBrowserBuiltIt() {
        Long owner = accounts.reserve("owner").getId();
        Long other = accounts.reserve("other").getId();
        accounts.link(other, "other-browser");
        builds.reserve("AB2C", "other-browser");
        ownership.take("AB2C", owner);

        assertTrue(ownership.claimable(other).isEmpty());
        assertFalse(ownership.claim(other, "AB2C"));
    }
}
