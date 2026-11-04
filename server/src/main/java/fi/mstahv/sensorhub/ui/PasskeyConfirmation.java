package fi.mstahv.sensorhub.ui;

import org.springframework.stereotype.Component;

import com.vaadin.flow.component.notification.Notification;

import in.virit.passkeyreauth.PasskeyReauthentication;

/**
 * "Is it still you?" before an action that gives something away.
 *
 * <p>Being signed in says a passkey was presented when the session began — on a
 * laptop that may since have been left open on the cottage table. The actions
 * routed through here hand a device, or the account itself, to somebody else:
 * sharing, an invitation, a handover, a code for another browser, a change of
 * who may see the readings. Each asks for the passkey again, with the device's
 * fingerprint, face or PIN, and runs only when that succeeds; the check happens
 * on the server, so nothing in the browser can skip it.
 *
 * <p>A dialog says first what is being confirmed, because the browser's own
 * passkey prompt can only ever talk about signing in.
 */
@Component
class PasskeyConfirmation {

    private final PasskeyReauthentication reauthentication;

    PasskeyConfirmation(PasskeyReauthentication reauthentication) {
        this.reauthentication = reauthentication;
    }

    /**
     * Runs {@code action} once the signed-in account's passkey has confirmed
     * {@code what}. Cancelling says nothing — the user knows they cancelled; any
     * other failure says why.
     */
    void then(String what, Runnable action) {
        reauthentication.runAfterVerification(what, action, failure -> {
            if (!failure.isCancelledByUser()) {
                Notification.show(failure.getMessage());
            }
        });
    }
}
