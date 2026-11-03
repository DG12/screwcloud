package fi.mstahv.sensorhub.ownership;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.store.FirmwareBuildRepository;

/**
 * Whose a device is.
 *
 * <p>A device becomes owned in one of two ways: an encrypted build by a
 * signed-in account, for an identifier nobody owns; or claiming a device that
 * one of the account's browsers built before the account existed. An owned
 * identifier can be built for by its owner alone — that is what keeps a stranger
 * from typing it into the build page, issuing a key of their own and taking the
 * identifier over when their board first reports.
 *
 * <p>Everything else about a device — its readings, names, thresholds — is keyed
 * by the identifier and does not care who owns it. Ownership moving, or ending,
 * moves nothing else.
 */
@Service
public class Ownership {

    /** Thrown when an identifier is somebody else's. */
    public static class OwnedByAnother extends RuntimeException {
        public OwnedByAnother(String deviceId) {
            super("The identifier " + deviceId + " belongs to another account");
        }
    }

    private final DeviceOwnerRepository owners;
    private final DeviceGrantRepository grants;
    private final FirmwareBuildRepository builds;
    private final Accounts accounts;
    private final Clock clock;

    @Autowired
    Ownership(DeviceOwnerRepository owners, DeviceGrantRepository grants,
              FirmwareBuildRepository builds, Accounts accounts) {
        this(owners, grants, builds, accounts, Clock.systemUTC());
    }

    Ownership(DeviceOwnerRepository owners, DeviceGrantRepository grants,
              FirmwareBuildRepository builds, Accounts accounts, Clock clock) {
        this.owners = owners;
        this.grants = grants;
        this.builds = builds;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** The owning account, or empty for a device nobody owns. */
    @Transactional(readOnly = true)
    public Optional<Long> ownerOf(String deviceId) {
        return record(deviceId).map(DeviceOwner::getAccountId);
    }

    /** The owner's username, for the pages that say whose a device is. */
    @Transactional(readOnly = true)
    public Optional<String> ownerNameOf(String deviceId) {
        return ownerOf(deviceId).flatMap(accounts::find).map(account -> account.getUsername());
    }

    /** Open for a device nobody owns. */
    @Transactional(readOnly = true)
    public AccessLevel levelOf(String deviceId) {
        return record(deviceId).map(DeviceOwner::getAccessLevel).orElse(AccessLevel.OPEN);
    }

    /**
     * Whether this account (or an anonymous visitor, for null) may build firmware
     * for the identifier: anybody for one nobody owns, the owner for an owned one.
     */
    @Transactional(readOnly = true)
    public boolean mayBuild(String deviceId, Long accountId) {
        return ownerOf(deviceId).map(owner -> owner.equals(accountId)).orElse(true);
    }

    /**
     * Makes the account the identifier's owner, as an encrypted build does. A
     * device the account already owns stays as it is.
     *
     * @throws OwnedByAnother if somebody else owns it
     */
    @Transactional
    public void take(String deviceId, Long accountId) {
        String normalised = normalise(deviceId);
        Optional<DeviceOwner> existing = owners.findByDeviceId(normalised);
        if (existing.isPresent()) {
            if (!existing.get().getAccountId().equals(accountId)) {
                throw new OwnedByAnother(normalised);
            }
            return;
        }
        owners.save(new DeviceOwner(normalised, accountId, clock.instant()));
    }

    /** The account's devices, by identifier. */
    @Transactional(readOnly = true)
    public List<DeviceOwner> ownedBy(Long accountId) {
        return owners.findByAccountIdOrderByDeviceIdAsc(accountId);
    }

    /**
     * Devices the account's browsers built that nobody owns yet. Recorded since
     * builds began remembering their browser; anything older cannot be found.
     */
    @Transactional(readOnly = true)
    public List<String> claimable(Long accountId) {
        List<String> browsers = accounts.clientIdsOf(List.of(accountId));
        if (browsers.isEmpty()) {
            return List.of();
        }
        List<String> built = builds.findBuiltBy(browsers);
        if (built.isEmpty()) {
            return List.of();
        }
        Set<String> owned = new HashSet<>(owners.findOwnedAmong(built));
        return built.stream().filter(deviceId -> !owned.contains(deviceId)).toList();
    }

    /**
     * Claims a device the account's browser built.
     *
     * @return whether it is now the account's
     */
    @Transactional
    public boolean claim(Long accountId, String deviceId) {
        String normalised = normalise(deviceId);
        if (!claimable(accountId).contains(normalised)) {
            return false;
        }
        owners.save(new DeviceOwner(normalised, accountId, clock.instant()));
        return true;
    }

    Optional<DeviceOwner> record(String deviceId) {
        return deviceId == null ? Optional.empty() : owners.findByDeviceId(normalise(deviceId));
    }

    Instant now() {
        return clock.instant();
    }

    static String normalise(String deviceId) {
        return deviceId.strip().toUpperCase(Locale.ROOT);
    }
}
