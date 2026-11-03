package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.router.RouterLink;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;

/**
 * Where this browser stands with accounts, and the way to the page that changes it.
 *
 * <p>Three states, said in the reader's terms: signed in; not signed in but
 * belonging to an account through a code; and neither, which is how almost
 * everyone uses this site and is said as an option rather than as a lack.
 */
class AccountLink extends Section {

    private final Accounts accounts;
    private final CurrentAccount currentAccount;
    private final Hint state = new Hint("");
    private final RouterLink link = new RouterLink();

    AccountLink(Accounts accounts, CurrentAccount currentAccount) {
        this.accounts = accounts;
        this.currentAccount = currentAccount;
        add(state, link);
        show(null);
    }

    /** Told once the browser token is known; until then only the session is. */
    void show(String clientId) {
        var signedIn = currentAccount.get();
        if (signedIn.isPresent()) {
            state.setText("Signed in as " + signedIn.get().getUsername() + ".");
            link.setText("Account");
            link.setRoute(AccountView.class);
            return;
        }
        var linked = accounts.accountOf(clientId).flatMap(accounts::find);
        state.setText(linked
                .map(account -> "This browser belongs to " + account.getUsername()
                        + ", without being signed in.")
                .orElse("No account needed. One is for owning encrypted devices and for "
                        + "sharing them."));
        link.setText(linked.isPresent() ? "Sign in" : "Sign in or create an account");
        link.setRoute(SignInView.class);
    }
}
