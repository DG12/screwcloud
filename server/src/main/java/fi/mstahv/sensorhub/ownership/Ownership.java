package fi.mstahv.sensorhub.ownership;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.BrowserLinked;
import fi.mstahv.sensorhub.account.OneTimeCode;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.store.AlertSubscriptionStore;
import fi.mstahv.sensorhub.store.ClientDeviceStore;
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

    /** Thrown when a change asks for something only an encrypted device can be. */
    public static class NotEncrypted extends RuntimeException {
        public NotEncrypted(String deviceId) {
            super(deviceId + " sends plain packets, which a restricted level cannot keep to");
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Ownership.class);

    private final DeviceOwnerRepository owners;
    private final DeviceGrantRepository grants;
    private final FirmwareBuildRepository builds;
    private final Accounts accounts;
    private final OneTimeCodes codes;
    private final DeviceKeys keys;
    private final ClientDeviceStore clientDevices;
    private final AlertSubscriptionStore alerts;
    private final Clock clock;

    @Autowired
    Ownership(DeviceOwnerRepository owners, DeviceGrantRepository grants,
              FirmwareBuildRepository builds, Accounts accounts, OneTimeCodes codes,
              DeviceKeys keys, ClientDeviceStore clientDevices, AlertSubscriptionStore alerts) {
        this(owners, grants, builds, accounts, codes, keys, clientDevices, alerts,
                Clock.systemUTC());
    }

    Ownership(DeviceOwnerRepository owners, DeviceGrantRepository grants,
              FirmwareBuildRepository builds, Accounts accounts, OneTimeCodes codes,
              DeviceKeys keys, ClientDeviceStore clientDevices, AlertSubscriptionStore alerts,
              Clock clock) {
        this.owners = owners;
        this.grants = grants;
        this.builds = builds;
        this.accounts = accounts;
        this.codes = codes;
        this.keys = keys;
        this.clientDevices = clientDevices;
        this.alerts = alerts;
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
        showOnBrowsersOf(accountId, normalised);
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
        showOnBrowsersOf(accountId, normalised);
        return true;
    }

    // ------------------------------------------------------------------------
    // Who may see it

    /** The owner and the accounts that have accepted a share: everybody a restricted level admits. */
    @Transactional(readOnly = true)
    public Set<Long> admittedAccounts(String deviceId) {
        Optional<DeviceOwner> owner = record(deviceId);
        if (owner.isEmpty()) {
            return Set.of();
        }
        Set<Long> admitted = new HashSet<>(grants.findAcceptedAccounts(owner.get().getDeviceId()));
        admitted.add(owner.get().getAccountId());
        return admitted;
    }

    /**
     * Sets the device's access level. Only its owner may, and only an encrypted
     * device goes above Open.
     *
     * <p>Raising it takes the device off every browser that the new level does
     * not admit — their lists and their alert choices — because a device left on
     * a list it can no longer be seen from is a card that only says "no".
     *
     * @return how many browsers lost the device
     * @throws NotEncrypted if a restricted level is asked for a plain device
     */
    @Transactional
    public int setLevel(Long ownerId, String deviceId, AccessLevel level) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        if (level.restricted() && !keys.isEncrypted(owner.getDeviceId())) {
            throw new NotEncrypted(owner.getDeviceId());
        }
        owner.setAccessLevel(level);
        return level.restricted() ? removeFromBrowsersNotAdmitted(owner.getDeviceId()) : 0;
    }

    /** How many browsers raising the device's level would take it from — said before asking. */
    @Transactional(readOnly = true)
    public int browsersNotAdmitted(String deviceId) {
        return browsersNotAdmittedList(normalise(deviceId)).size();
    }

    private int removeFromBrowsersNotAdmitted(String deviceId) {
        List<String> removed = browsersNotAdmittedList(deviceId);
        for (String clientId : removed) {
            clientDevices.remove(clientId, deviceId);
            alerts.forget(clientId, deviceId);
        }
        return removed.size();
    }

    private List<String> browsersNotAdmittedList(String deviceId) {
        Set<String> admitted = new HashSet<>(accounts.clientIdsOf(admittedAccounts(deviceId)));
        return clientDevices.clientsWith(deviceId).stream()
                .filter(clientId -> !admitted.contains(clientId))
                .toList();
    }

    // ------------------------------------------------------------------------
    // Sharing

    /**
     * Shares the device with an account by its username, at once: it is on the
     * recipient's device lists the next time they look, and they can hide it
     * there or leave the share from their account page. The owner confirmed it
     * with a passkey, naming the recipient — that is the passkey moment the Light
     * level asks for; nothing waits for the recipient.
     *
     * <p>Sharing again with somebody it is already shared with changes nothing,
     * so a device the recipient has hidden from a list does not come back.
     *
     * <p>The caller gets no answer about whether the name exists: the form says
     * the same thing either way, so it cannot be used to find out who has an
     * account here.
     */
    @Transactional
    public void shareWith(Long ownerId, String deviceId, String username) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        accounts.find(username)
                .filter(recipient -> !recipient.getId().equals(ownerId))
                .filter(recipient -> grants.findByDeviceIdAndAccountId(owner.getDeviceId(),
                        recipient.getId()).isEmpty())
                .ifPresent(recipient -> {
                    DeviceGrant grant = new DeviceGrant(owner.getDeviceId(), recipient.getId(),
                            clock.instant());
                    grant.accept(clock.instant());
                    grants.save(grant);
                    showOnBrowsersOf(recipient.getId(), owner.getDeviceId());
                });
    }

    /** An invitation code; whoever enters it signed in gets the device shared with them. */
    @Transactional
    public String invite(Long ownerId, String deviceId) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        return codes.issue(OneTimeCode.Purpose.SHARE, ownerId, owner.getDeviceId());
    }

    /** The devices shared with this account and accepted. */
    @Transactional(readOnly = true)
    public List<DeviceGrant> sharedWith(Long accountId) {
        return grants.findByAccountIdOrderByDeviceIdAsc(accountId).stream()
                .filter(DeviceGrant::isAccepted)
                .toList();
    }

    /** Who the device is shared with, for its owner. */
    @Transactional(readOnly = true)
    public List<DeviceGrant> sharesOf(Long ownerId, String deviceId) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        return grants.findByDeviceIdOrderByOfferedAtAsc(owner.getDeviceId());
    }

    /** Leaving a share is the recipient's right as much as withdrawing it is the owner's. */
    @Transactional
    public void leave(Long accountId, String deviceId) {
        grants.findByDeviceIdAndAccountId(normalise(deviceId), accountId).ifPresent(grant -> {
            grants.delete(grant);
            grants.flush();
            removeFromBrowsersNotAdmittedIfRestricted(grant.getDeviceId());
        });
    }

    /** The owner takes a share back. */
    @Transactional
    public void withdraw(Long ownerId, String deviceId, Long accountId) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        leave(accountId, owner.getDeviceId());
    }

    /**
     * Redeems a code typed by a signed-in account: an invitation shares the
     * device with it, a handover makes it the owner.
     *
     * @return the device the code was for, or empty for a code that does not work
     */
    @Transactional
    public Optional<Redeemed> redeem(Long accountId, String code) {
        Optional<OneTimeCode> share = codes.redeem(OneTimeCode.Purpose.SHARE, code);
        if (share.isPresent()) {
            String deviceId = share.get().getDeviceId();
            if (ownerOf(deviceId).filter(owner -> owner.equals(share.get().getAccountId())).isEmpty()) {
                return Optional.empty();  // the inviter no longer owns it
            }
            if (!ownerOf(deviceId).orElseThrow().equals(accountId)) {
                DeviceGrant grant = grants.findByDeviceIdAndAccountId(deviceId, accountId)
                        .orElseGet(() -> grants.save(new DeviceGrant(deviceId, accountId, clock.instant())));
                grant.accept(clock.instant());
            }
            showOnBrowsersOf(accountId, deviceId);
            return Optional.of(new Redeemed(deviceId, false));
        }
        Optional<OneTimeCode> handover = codes.redeem(OneTimeCode.Purpose.HANDOVER, code);
        if (handover.isPresent()) {
            String deviceId = handover.get().getDeviceId();
            DeviceOwner owner = owners.findByDeviceId(deviceId).orElse(null);
            if (owner == null || !owner.getAccountId().equals(handover.get().getAccountId())) {
                return Optional.empty();  // released or handed elsewhere meanwhile
            }
            handOver(owner, accountId);
            return Optional.of(new Redeemed(deviceId, true));
        }
        return Optional.empty();
    }

    /** What a redeemed code was for. */
    public record Redeemed(String deviceId, boolean nowOwner) {
    }

    // ------------------------------------------------------------------------
    // The account's devices on its browsers' lists

    /**
     * Puts a device the account has just gained — shared with it, redeemed,
     * handed over, built or claimed — on the device list of every browser the account
     * has, so nobody has to be told its identifier as well as given access.
     * A browser that already lists it is left as it is.
     */
    private void showOnBrowsersOf(Long accountId, String deviceId) {
        accounts.browsersOf(accountId).forEach(browser ->
                clientDevices.add(browser.getClientId(), deviceId));
    }

    /**
     * Brings a browser's list up to its account's: whatever the account's other
     * browsers list is listed here too — the account shares one list, see
     * {@link DeviceLists}. A browser that has just joined also gets every device
     * the account owns or is shared, listed anywhere or not.
     *
     * <p>A browser recognised again gets only what its siblings list, so a
     * device hidden everywhere stays hidden.
     */
    @EventListener
    @Transactional
    public void browserLinked(BrowserLinked linked) {
        accounts.browsersOf(linked.accountId()).stream()
                .map(browser -> browser.getClientId())
                .filter(sibling -> !sibling.equals(linked.clientId()))
                .flatMap(sibling -> clientDevices.devicesFor(sibling).stream())
                .distinct()
                .forEach(deviceId -> clientDevices.add(linked.clientId(), deviceId));
        if (linked.joined()) {
            ownedBy(linked.accountId()).forEach(owned ->
                    clientDevices.add(linked.clientId(), owned.getDeviceId()));
            sharedWith(linked.accountId()).forEach(share ->
                    clientDevices.add(linked.clientId(), share.getDeviceId()));
        }
    }

    // ------------------------------------------------------------------------
    // Handing over

    /** A code that makes whoever enters it the owner; replaces any earlier one. */
    @Transactional
    public String startHandover(Long ownerId, String deviceId) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        codes.withdraw(OneTimeCode.Purpose.HANDOVER, owner.getDeviceId());
        return codes.issue(OneTimeCode.Purpose.HANDOVER, ownerId, owner.getDeviceId());
    }

    @Transactional
    public void cancelHandover(Long ownerId, String deviceId) {
        DeviceOwner owner = ownedRecord(ownerId, deviceId);
        codes.withdraw(OneTimeCode.Purpose.HANDOVER, owner.getDeviceId());
    }

    /** When the waiting handover code stops working, if there is one. */
    @Transactional(readOnly = true)
    public Optional<Instant> handoverPending(String deviceId) {
        return codes.pending(OneTimeCode.Purpose.HANDOVER, normalise(deviceId));
    }

    /*
       The level stays as it was, so a Strong device is not open for a moment in
       between. The shares go: who sees the device is the new owner's decision,
       and the previous owner's browsers stop seeing it at a restricted level.
    */
    private void handOver(DeviceOwner owner, Long newOwner) {
        String deviceId = owner.getDeviceId();
        Long previous = owner.getAccountId();
        owner.handOver(newOwner, clock.instant());
        grants.deleteByDeviceId(deviceId);
        codes.withdraw(OneTimeCode.Purpose.SHARE, deviceId);
        codes.withdraw(OneTimeCode.Purpose.HANDOVER, deviceId);
        grants.flush();
        removeFromBrowsersNotAdmittedIfRestricted(deviceId);
        showOnBrowsersOf(newOwner, deviceId);
        log.info("Device {} handed over from account {} to account {}", deviceId, previous, newOwner);
    }

    // ------------------------------------------------------------------------
    // Releasing (administrator)

    /**
     * Ends ownership of a device, for an administrator rescuing it from an
     * account nobody can sign in to any more. The owner, the shares, the codes
     * and the keys go; the level is Open again, since there is nobody to choose
     * otherwise. The readings, names and settings stay.
     *
     * <p>The device's sealed packets stop being accepted until somebody builds
     * for the identifier again — which, once signed in and encrypting, makes them
     * its owner.
     */
    @Transactional
    public boolean release(String deviceId, String administrator) {
        String normalised = normalise(deviceId);
        Optional<DeviceOwner> owner = owners.findByDeviceId(normalised);
        if (owner.isEmpty()) {
            return false;
        }
        Long previous = owner.get().getAccountId();
        owners.delete(owner.get());
        grants.deleteByDeviceId(normalised);
        codes.withdraw(OneTimeCode.Purpose.SHARE, normalised);
        codes.withdraw(OneTimeCode.Purpose.HANDOVER, normalised);
        keys.forget(normalised);
        log.warn("Device {} released from account {} by administrator {}",
                normalised, previous, administrator);
        return true;
    }

    private void removeFromBrowsersNotAdmittedIfRestricted(String deviceId) {
        if (levelOf(deviceId).restricted()) {
            removeFromBrowsersNotAdmitted(deviceId);
        }
    }

    /** The device's row, if this account owns it. */
    private DeviceOwner ownedRecord(Long ownerId, String deviceId) {
        DeviceOwner owner = record(deviceId).orElseThrow(() ->
                new IllegalArgumentException(deviceId + " is not owned by anyone"));
        if (!owner.getAccountId().equals(ownerId)) {
            throw new OwnedByAnother(owner.getDeviceId());
        }
        return owner;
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
