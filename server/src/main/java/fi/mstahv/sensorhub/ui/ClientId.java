package fi.mstahv.sensorhub.ui;

import java.util.UUID;
import java.util.function.Consumer;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.WebStorage;
import com.vaadin.flow.component.page.WebStorage.Storage;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;

/**
 * The browser token that lets the device list be remembered without user
 * accounts.
 *
 * <p>The browser generates a random token on its first visit and stores it in
 * localStorage. This is not a security mechanism: the token is readable in the
 * browser, and knowing it grants nothing that knowing a device identifier would
 * not already grant. The point is only to remember choices.
 *
 * <p>A browser can also belong to an account (see {@code Accounts}): signing in
 * links it, and so does a code typed on the sign-in page. The token stays the
 * key either way, which is why nothing keyed by it had to change.
 *
 * <p>localStorage rather than sessionStorage, so the list survives closing a
 * tab. Clearing browser data resets the list — an acceptable price for not
 * needing a login.
 */
final class ClientId {

    static final String STORAGE_KEY = "sensorhub.clientId";

    private ClientId() {
    }

    /**
     * Reads the token from the browser and creates one if absent. Calls
     * {@code onResolved} only once the value is known, because reading
     * WebStorage requires a round trip to the browser.
     *
     * <p>The UI is passed explicitly rather than relying on
     * {@code UI.getCurrent()}, since the call happens during attach and there is
     * no need to depend on thread-local state.
     */
    static void resolve(UI ui, Consumer<String> onResolved) {
        WebStorage.getItem(ui, Storage.LOCAL_STORAGE, STORAGE_KEY, stored -> {
            String token;
            if (stored == null || stored.isBlank()) {
                token = UUID.randomUUID().toString();
                WebStorage.setItem(ui, Storage.LOCAL_STORAGE, STORAGE_KEY, token);
            } else {
                token = stored;
            }
            linkToSignedInAccount(ui, token);
            onResolved.accept(token);
        });
    }

    /**
     * A browser signed in to an account belongs to it.
     *
     * <p>Here, where every view learns the token, rather than at the moment of
     * signing in: a passkey sign-in is a fetch followed by a page load, and the
     * token is in localStorage, which only the page can read. Doing it on every
     * resolution also covers a browser that was removed from the account on
     * another screen and then signs in again.
     *
     * <p>The beans come through the instantiator because this is a static helper
     * called from views, not a bean of its own.
     */
    private static void linkToSignedInAccount(UI ui, String token) {
        var instantiator = ui.getSession().getService().getInstantiator();
        instantiator.getOrCreate(CurrentAccount.class).id()
                .ifPresent(accountId -> instantiator.getOrCreate(Accounts.class).link(accountId, token));
    }
}
