package fi.mstahv.sensorhub.ui;

import java.time.LocalDate;

import com.flowingcode.vaadin.addons.relativetime.RelativeTime;
import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.theme.aura.Aura;

import org.vaadin.firitin.layouts.Column;
import org.vaadin.firitin.layouts.NavigationView;

import jakarta.annotation.security.PermitAll;

import fi.mstahv.sensorhub.account.AccountClient;
import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.account.OneTimeCode;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.account.UserAccount;
import fi.mstahv.sensorhub.account.WebAuthnJs;
import fi.mstahv.sensorhub.ownership.DeviceGrant;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.store.DeviceSettingsStore;

/**
 * The signed-in account: its passkeys, its browsers, and the way out.
 *
 * <p>Passkeys first, because they are what the account is: with none left nobody
 * can sign in to it, which is why the last one cannot be removed here and why
 * adding a second — on another phone, a laptop — is offered prominently. There
 * is no email address to recover by.
 *
 * <p>Then the browsers that belong to the account, and the code that adds
 * another without a passkey on it.
 *
 * <p>Removing a passkey, issuing that code, accepting a share and using a code
 * ask for a passkey again first ({@link PasskeyConfirmation}): each changes who
 * the account is or what it sees, and the session may be an old one on a screen
 * somebody else is now at. Accepting this way is also what makes the Light
 * level's "a passkey when the device is taken into use" literal.
 */
@Route("account")
@PageTitle("Account · ScrewCloud")
@PermitAll
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("/styles/sunset-glass.css")
public class AccountView extends NavigationView implements BeforeEnterObserver {

    private final Accounts accounts;
    private final CurrentAccount currentAccount;
    private final Ownership ownership;
    private final DeviceSettingsStore deviceSettings;
    private final PasskeyConfirmation confirmation;

    private final Span signedInAs = new Span();
    private final Passkeys passkeys = new Passkeys();
    private final Browsers browsers = new Browsers();
    private final Devices devices = new Devices();
    private final SharedWithYou shared = new SharedWithYou();

    private UserAccount account;
    private String clientId;

    public AccountView(Accounts accounts, CurrentAccount currentAccount, Ownership ownership,
                       DeviceSettingsStore deviceSettings, PasskeyConfirmation confirmation) {
        super("Account", DeviceListView.class, "Devices");
        this.accounts = accounts;
        this.currentAccount = currentAccount;
        this.ownership = ownership;
        this.deviceSettings = deviceSettings;
        this.confirmation = confirmation;
        Button signOut = new Button("Sign out", click -> currentAccount.signOut());
        add(new Paragraph(signedInAs), devices, shared, passkeys, browsers, signOut);
    }

    /**
     * {@code @PermitAll} lets in any authenticated session, and a sign-up whose
     * passkey has not arrived yet is one. Only a session that has presented a
     * passkey is signed in, so the rest go to the sign-in page.
     */
    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        currentAccount.get().ifPresentOrElse(signedIn -> {
            account = signedIn;
            signedInAs.setText("Signed in as " + signedIn.getUsername());
            passkeys.refresh();
            devices.refresh();
            shared.refresh();
            if (currentAccount.isAdministrator()) {
                signedInAs.add(new Span(" · "), new RouterLink("Administration", AdminView.class));
            }
        }, () -> event.forwardTo(SignInView.class));
    }

    /**
     * The account's passkeys. The last one cannot be removed: an account without
     * a passkey is one nobody can sign in to, and its devices could then only be
     * rescued by an administrator.
     */
    private class Passkeys extends Section {

        private final Column rows = new Column();

        Passkeys() {
            Button add = new Button("Add a passkey", click -> addPasskey());
            add(new SectionHeading("Passkeys"),
                    new Hint("Add one on a second device too — a phone and a laptop, say. "
                            + "Without any, nobody can sign in to this account and there is no "
                            + "email address to recover it by."),
                    rows, add);
        }

        void refresh() {
            rows.removeAll();
            var all = accounts.passkeysOf(account.getId());
            for (Accounts.PasskeyInfo passkey : all) {
                rows.add(new PasskeyRow(passkey, all.size() > 1));
            }
        }

        private void addPasskey() {
            UI ui = UI.getCurrent();
            // On the request thread; see SignInView.
            WebAuthnJs.register(ui, "Passkey added " + LocalDate.now(ClientTimeZone.get()))
                    .whenComplete((done, failure) -> {
                        if (failure != null) {
                            Notification.show("No passkey was added.");
                        } else {
                            Notification.show("Passkey added");
                            refresh();
                        }
                    });
        }

        private class PasskeyRow extends HorizontalLayout {
            PasskeyRow(Accounts.PasskeyInfo passkey, boolean removable) {
                setAlignItems(FlexComponent.Alignment.BASELINE);
                add(new Span(passkey.label() == null ? "Passkey" : passkey.label()));
                if (passkey.lastUsed() != null) {
                    add(new SecondaryText("used"), new RelativeTime(passkey.lastUsed()));
                }
                Button remove = new Button("Remove", click -> confirmation.then(
                        "Remove the passkey " + (passkey.label() == null ? "" : "\"" + passkey.label() + "\""),
                        () -> {
                            if (accounts.removePasskey(account.getId(), passkey.id())) {
                                Notification.show("Passkey removed");
                            }
                            refresh();
                        }));
                remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                remove.setEnabled(removable);
                add(remove);
            }
        }
    }

    /**
     * The browsers that belong to the account, and a code for one more.
     *
     * <p>A browser joined with a code sees what the account's devices show to its
     * browsers, but it is not signed in: building firmware and the Strong level
     * still ask for a passkey there.
     */
    private class Browsers extends Section {

        private final Column rows = new Column();
        private final Column code = new Column();

        Browsers() {
            Button issue = new Button("Get a code for another browser", click -> confirmation.then(
                    "Let another browser into this account", this::issueCode));
            add(new SectionHeading("Browsers"),
                    new Hint("Browsers that belong to this account see its devices, including the "
                            + "ones shared with it."),
                    rows, issue, code);
        }

        void refresh() {
            rows.removeAll();
            for (AccountClient browser : accounts.browsersOf(account.getId())) {
                rows.add(new BrowserRow(browser));
            }
        }

        private void issueCode() {
            String issued = accounts.issueLinkCode(account.getId());
            code.removeAll();
            Span shown = new Span(group(issued));
            shown.getStyle().setFontSize("1.5rem").setFontWeight("600");
            code.add(shown, new Hint("On the other browser: Sign in → \"Passkey on another "
                    + "device?\" and type this code. It works once, for "
                    + OneTimeCodes.lifetime(OneTimeCode.Purpose.LINK_BROWSER).toMinutes()
                    + " minutes."));
        }

        private class BrowserRow extends HorizontalLayout {
            BrowserRow(AccountClient browser) {
                setAlignItems(FlexComponent.Alignment.BASELINE);
                boolean thisOne = browser.getClientId().equals(clientId);
                add(new Span(thisOne ? "This browser" : "Browser …"
                                + browser.getClientId().substring(browser.getClientId().length() - 4)),
                        new SecondaryText("joined"), new RelativeTime(browser.getLinkedAt()));
                Button remove = new Button(thisOne ? "Leave" : "Remove", click -> {
                    accounts.unlink(account.getId(), browser.getClientId());
                    refresh();
                });
                remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                add(remove);
            }
        }
    }

    /**
     * The devices the account owns, and the ones its browsers built that it
     * could claim.
     *
     * <p>Claiming is offered rather than automatic: a browser that built for an
     * identifier once may have built for somebody else's device, and owning it
     * means nobody else can rebuild it.
     */
    private class Devices extends Section {

        private final Column owned = new Column();
        private final Column claimable = new Column();

        Devices() {
            add(new SectionHeading("Your devices"), owned, claimable);
        }

        void refresh() {
            owned.removeAll();
            claimable.removeAll();
            var mine = ownership.ownedBy(account.getId());
            if (mine.isEmpty()) {
                owned.add(new Hint("None yet. A device becomes yours when you build its firmware "
                        + "with encryption while signed in."));
            }
            for (var device : mine) {
                owned.add(new HorizontalLayout(FlexComponent.Alignment.BASELINE,
                        new RouterLink(deviceSettings.displayNameFor(device.getDeviceId()),
                                DashboardView.class, device.getDeviceId()),
                        new SecondaryText(device.getDeviceId() + " · "
                                + device.getAccessLevel().caption()),
                        new RouterLink("Access and sharing", DeviceSettingsView.class,
                                device.getDeviceId())));
            }
            var unclaimed = ownership.claimable(account.getId());
            if (!unclaimed.isEmpty()) {
                claimable.add(new Hint("Built from your browsers before you had an account. "
                        + "Claiming one means only you can build its firmware from now on."));
            }
            for (String deviceId : unclaimed) {
                Button claim = new Button("Claim", click -> {
                    if (ownership.claim(account.getId(), deviceId)) {
                        Notification.show(deviceId + " is yours");
                    }
                    refresh();
                });
                claim.addThemeVariants(ButtonVariant.LUMO_SMALL);
                claimable.add(new HorizontalLayout(FlexComponent.Alignment.BASELINE,
                        new Span(deviceSettings.displayNameFor(deviceId)),
                        new SecondaryText(deviceId), claim));
            }
        }
    }

    /**
     * Devices other accounts share with this one: offers to accept or decline,
     * shares to leave, and the field for an invitation or a handover code.
     *
     * <p>Accepting happens here, with the passkey asked for again at that moment:
     * the once that the Light level asks for.
     */
    private class SharedWithYou extends Section {

        private final Column offers = new Column();
        private final Column accepted = new Column();
        private final TextField code = new TextField("Have a code?");

        SharedWithYou() {
            code.setWidth("14rem");
            code.setHelperText("An invitation to a device, or a handover");
            Button use = new Button("Use the code", click -> {
                if (!code.getValue().isBlank()) {
                    confirmation.then("Use the code " + code.getValue().strip(), this::redeem);
                }
            });
            add(new SectionHeading("Shared with you"), offers, accepted,
                    new HorizontalLayout(FlexComponent.Alignment.BASELINE, code, use));
        }

        void refresh() {
            offers.removeAll();
            accepted.removeAll();
            for (DeviceGrant offer : ownership.offersFor(account.getId())) {
                String deviceId = offer.getDeviceId();
                String from = ownership.ownerNameOf(deviceId).orElse("?");
                Button accept = new Button("Accept", click -> confirmation.then(
                        "Accept " + deviceSettings.displayNameFor(deviceId) + " from " + from, () -> {
                            ownership.acceptOffer(account.getId(), deviceId);
                            Notification.show(deviceId + " is shared with you, and on your device list");
                            refresh();
                        }));
                accept.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
                Button decline = new Button("Decline", click -> {
                    ownership.leave(account.getId(), deviceId);
                    refresh();
                });
                decline.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                offers.add(new HorizontalLayout(FlexComponent.Alignment.BASELINE,
                        new Span(from + " offers " + deviceSettings.displayNameFor(deviceId)),
                        accept, decline));
            }
            for (DeviceGrant share : ownership.sharedWith(account.getId())) {
                String deviceId = share.getDeviceId();
                Button leave = new Button("Leave", click -> {
                    ownership.leave(account.getId(), deviceId);
                    refresh();
                });
                leave.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                accepted.add(new HorizontalLayout(FlexComponent.Alignment.BASELINE,
                        new RouterLink(deviceSettings.displayNameFor(deviceId), DashboardView.class,
                                deviceId),
                        new SecondaryText("from " + ownership.ownerNameOf(deviceId).orElse("?")),
                        leave));
            }
            if (offers.getComponentCount() == 0 && accepted.getComponentCount() == 0) {
                offers.add(new SecondaryText("Nothing yet."));
            }
        }

        private void redeem() {
            ownership.redeem(account.getId(), code.getValue()).ifPresentOrElse(redeemed -> {
                code.clear();
                code.setInvalid(false);
                if (redeemed.nowOwner()) {
                    /*
                       The previous owner downloaded a firmware image with the
                       current key in it. A rebuild issues a new one.
                    */
                    Notification.show(redeemed.deviceId() + " is yours now. Build its firmware "
                            + "again with encryption to give it a key the previous owner never had.",
                            10000, Notification.Position.MIDDLE);
                } else {
                    Notification.show(redeemed.deviceId() + " is shared with you, and on your device list");
                }
                devices.refresh();
                refresh();
            }, () -> {
                code.setInvalid(true);
                code.setErrorMessage("That code does not work. It may have been used or expired.");
            });
        }
    }

    /** "ABCD EFGH", which is how an eight-character code is read aloud and typed back. */
    static String group(String code) {
        StringBuilder grouped = new StringBuilder();
        for (int i = 0; i < code.length(); i++) {
            if (i > 0 && i % 4 == 0) {
                grouped.append(' ');
            }
            grouped.append(code.charAt(i));
        }
        return grouped.toString();
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        ClientId.resolve(attachEvent.getUI(), resolved -> {
            clientId = resolved;
            if (account != null) {
                browsers.refresh();
                // Claimable devices are found by browser, and this one may only now be linked.
                devices.refresh();
            }
        });
    }
}
