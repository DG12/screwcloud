package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.theme.aura.Aura;

import org.vaadin.firitin.layouts.NavigationView;

import jakarta.validation.ConstraintViolationException;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.account.UserAccount;
import fi.mstahv.sensorhub.account.WebAuthnJs;
import fi.mstahv.sensorhub.validation.Username;

/**
 * Signing in, creating an account, and joining a browser to one with a code.
 *
 * <p>Three ways in, on one page, because a reader arriving here does not yet know
 * which of them is theirs: somebody with a passkey signs in, somebody without an
 * account makes one, and somebody whose passkey lives on their phone can bring
 * this browser along with a code from the phone instead.
 *
 * <p>None of it is required for anything that worked before accounts existed.
 * The page says so first, because the reader who wanders in from the front page
 * deserves to know they can wander out again.
 *
 * <p>A {@code ?continue=} parameter brings the reader back to where they were —
 * a Strong device's page asking for a passkey, say. Only a path within this site
 * is followed.
 */
@Route("sign-in")
@PageTitle("Sign in · ScrewCloud")
@AnonymousAllowed
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("/styles/sunset-glass.css")
public class SignInView extends NavigationView implements BeforeEnterObserver {

    private final Accounts accounts;
    private final CurrentAccount currentAccount;

    /** Where to go once signed in; the front page unless the URL said otherwise. */
    private String continueTo = "";

    /** This browser's token, or null until the browser has answered. */
    private String clientId;

    public SignInView(Accounts accounts, CurrentAccount currentAccount) {
        super("Sign in", DeviceListView.class, "Devices");
        this.accounts = accounts;
        this.currentAccount = currentAccount;
        add(new Hint("Optional. Everything else on this site works without an account. An "
                        + "account is what owns encrypted devices, and what devices are shared "
                        + "with; it has a username and passkeys, and no password."),
                new WithPasskey(), new NewAccount(), new WithCode());
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        continueTo = event.getLocation().getQueryParameters()
                .getSingleParameter("continue")
                .filter(SignInView::isLocalPath)
                .orElse("");
    }

    /**
     * Only a path on this site: no scheme, no host, and not the {@code //host}
     * form that a browser reads as another site. Anything else is ignored rather
     * than refused, since the reader did nothing wrong by following a link.
     */
    static boolean isLocalPath(String path) {
        return path.matches("[A-Za-z0-9/_.-]*") && !path.startsWith("/") && !path.contains("..");
    }

    /** The URL that adds the way back to this page, for a view that sends the reader here. */
    static String returningTo(String path) {
        return "sign-in?continue=" + path;
    }

    private void proceed(UI ui) {
        // A full load, so every part of the page is rendered as the signed-in session.
        ui.getPage().setLocation(continueTo.isEmpty() ? "account" : continueTo);
    }

    private class WithPasskey extends Section {
        WithPasskey() {
            Button signIn = new Button("Sign in with a passkey", click -> signIn());
            signIn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            add(new SectionHeading("Have an account?"), signIn);
        }

        private void signIn() {
            UI ui = UI.getCurrent();
            /*
               No ui.access around the callback: the future completes while the
               browser's answer is being handled, on the request thread with the
               session locked — and the request is what the sign-in is saved to.
            */
            WebAuthnJs.authenticate(ui).whenComplete((done, failure) -> {
                if (failure != null) {
                    Notification.show("Not signed in. The passkey was not accepted, "
                            + "or the dialog was closed.");
                } else {
                    proceed(ui);
                }
            });
        }
    }

    /**
     * A username and a passkey, made in one go.
     *
     * <p>The account row is made before the passkey because Spring Security asks
     * for it by name while the passkey is being created; if the passkey never
     * comes — the system dialog cancelled, the browser without passkey support —
     * the row is removed again and the name is free.
     */
    private class NewAccount extends Section {

        private final TextField username = new TextField("Username");

        NewAccount() {
            username.setMaxLength(Username.MAX_LENGTH);
            username.setWidth("min(16rem, 100%)");
            Button create = new Button("Create an account", click -> create());
            add(new SectionHeading("New here?"), username,
                    new Hint("3 to 32 letters, digits, dots, dashes or underscores. Others use "
                            + "it to share devices with you. Your browser will then ask to "
                            + "create a passkey: a fingerprint, a face or a screen lock."),
                    create);
        }

        private void create() {
            UserAccount account;
            try {
                account = accounts.reserve(username.getValue());
            } catch (Accounts.UsernameTaken taken) {
                username.setInvalid(true);
                username.setErrorMessage("That username is taken");
                return;
            } catch (ConstraintViolationException invalid) {
                username.setInvalid(true);
                username.setErrorMessage(invalid.getConstraintViolations().iterator().next().getMessage());
                return;
            }
            username.setInvalid(false);
            currentAccount.beginSignUp(account);
            UI ui = UI.getCurrent();
            // On the request thread, like WithPasskey's; see there.
            WebAuthnJs.register(ui, "First passkey").whenComplete((done, failure) -> {
                if (failure != null) {
                    currentAccount.cancelSignUp();
                    accounts.abandon(account.getUsername());
                    Notification.show("No account was made: the passkey was not created.");
                    return;
                }
                currentAccount.completeSignUp(account);
                accounts.link(account.getId(), clientId);
                proceed(ui);
            });
        }
    }

    /**
     * Bringing this browser into an account without a passkey on it: the code
     * comes from the account page of a browser that is signed in.
     *
     * <p>A browser joined this way sees what the account's devices show to its
     * browsers. It is not signed in — building firmware and anything at the Strong
     * level still need a passkey.
     */
    private class WithCode extends Section {

        private final TextField code = new TextField("Code");

        WithCode() {
            code.setWidth("12rem");
            Button join = new Button("Join this browser", click -> join());
            add(new SectionHeading("Passkey on another device?"),
                    new Hint("Sign in there, open Account, and ask for a code for this browser."),
                    code, join);
        }

        private void join() {
            if (clientId == null) {
                Notification.show("One moment — the page is still starting up. Try again.");
                return;
            }
            accounts.redeemLinkCode(code.getValue(), clientId).ifPresentOrElse(account -> {
                code.clear();
                Notification.show("This browser now belongs to " + account.getUsername());
                getUI().ifPresent(ui -> ui.navigate(DeviceListView.class));
            }, () -> {
                code.setInvalid(true);
                code.setErrorMessage("That code does not work. Codes last ten minutes and work once.");
            });
        }
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        ClientId.resolve(attachEvent.getUI(), resolved -> clientId = resolved);
    }
}
