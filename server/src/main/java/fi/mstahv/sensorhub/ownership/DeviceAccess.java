package fi.mstahv.sensorhub.ownership;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.account.Accounts;

/**
 * May this viewer see this device's readings — the one question every route to
 * the readings asks: the device's own page, its card on the front page, and the
 * notifications.
 *
 * <p>Asked here rather than in each view so that the rule exists once. The views
 * decide only how to say no.
 */
@Service
public class DeviceAccess {

    /** Who is asking: a browser, and the account signed in to its session, if any. */
    public record Viewer(String clientId, Long signedInAccount) {

        public static Viewer anonymous(String clientId) {
            return new Viewer(clientId, null);
        }
    }

    public enum Answer {
        /** Shown. */
        ALLOWED,
        /** The browser belongs to an account that may see it, but Strong wants a passkey now. */
        SIGN_IN,
        /** Not for this viewer. */
        DENIED
    }

    private final Ownership ownership;
    private final Accounts accounts;

    DeviceAccess(Ownership ownership, Accounts accounts) {
        this.ownership = ownership;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public Answer check(String deviceId, Viewer viewer) {
        AccessLevel level = ownership.levelOf(deviceId);
        if (!level.restricted()) {
            return Answer.ALLOWED;
        }
        Set<Long> admitted = ownership.admittedAccounts(deviceId);
        if (viewer.signedInAccount() != null && admitted.contains(viewer.signedInAccount())) {
            return Answer.ALLOWED;
        }
        boolean browserAdmitted = accounts.accountOf(viewer.clientId())
                .map(admitted::contains)
                .orElse(false);
        if (!browserAdmitted) {
            return Answer.DENIED;
        }
        return level == AccessLevel.STRONG ? Answer.SIGN_IN : Answer.ALLOWED;
    }

    public boolean allowed(String deviceId, Viewer viewer) {
        return check(deviceId, viewer) == Answer.ALLOWED;
    }

    /**
     * Whether a notification about the device may go to this browser at all. A
     * notification has no session behind it, so Strong asks no more than Light
     * here — what it changes is the wording; see {@link #anonymousNotifications}.
     */
    @Transactional(readOnly = true)
    public boolean mayNotify(String deviceId, String clientId) {
        if (!ownership.levelOf(deviceId).restricted()) {
            return true;
        }
        Set<Long> admitted = new HashSet<>(ownership.admittedAccounts(deviceId));
        return accounts.accountOf(clientId).map(admitted::contains).orElse(false);
    }

    /**
     * Whether notifications about the device must not say which device they are
     * about. A notification appears on a lock screen, where nobody has presented
     * anything.
     */
    @Transactional(readOnly = true)
    public boolean anonymousNotifications(String deviceId) {
        return ownership.levelOf(deviceId) == AccessLevel.STRONG;
    }
}
