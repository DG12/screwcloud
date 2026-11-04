package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.theme.aura.Aura;

import org.vaadin.firitin.layouts.NavigationView;

import jakarta.annotation.security.RolesAllowed;

import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.validation.DeviceId;

/**
 * The administrator's one errand: releasing a device whose owner can no longer
 * sign in.
 *
 * <p>Administrators are named in the server's configuration, not granted here,
 * and this page needs a passkey in the session like the Strong level does. It
 * looks a device up first and says whose it is before offering the button, so
 * that a typo releases nothing, and asks for the passkey again before
 * releasing, see {@link PasskeyConfirmation}.
 */
@Route("admin")
@PageTitle("Administration · ScrewCloud")
@RolesAllowed("ADMIN")
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("/styles/sunset-glass.css")
public class AdminView extends NavigationView implements BeforeEnterObserver {

    private final Ownership ownership;
    private final DeviceKeys keys;
    private final CurrentAccount currentAccount;
    private final PasskeyConfirmation confirmation;

    private final TextField deviceId = new TextField("Device ID");
    private final Section found = new Section();

    public AdminView(Ownership ownership, DeviceKeys keys, CurrentAccount currentAccount,
                     PasskeyConfirmation confirmation) {
        super("Administration", AccountView.class, "Account");
        this.ownership = ownership;
        this.keys = keys;
        this.currentAccount = currentAccount;
        this.confirmation = confirmation;
        deviceId.setMaxLength(DeviceId.MAX_LENGTH);
        deviceId.setWidth("8rem");
        Button look = new Button("Look up", click -> lookUp());
        add(new SectionHeading("Release a device"),
                new Hint("For a device whose owner has lost every passkey. Releasing removes its "
                        + "owner, its shares and its keys and makes it Open; its readings and "
                        + "settings stay. Its encrypted packets are refused until somebody builds "
                        + "for the ID again, and whoever does becomes its owner."),
                new HorizontalLayout(FlexComponent.Alignment.BASELINE, deviceId, look), found);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        // The role comes with the session; the passkey mark is what proves it is still the person.
        if (!currentAccount.isAdministrator()) {
            event.forwardTo(SignInView.class);
        }
    }

    private void lookUp() {
        found.removeAll();
        String id = deviceId.getValue().strip().toUpperCase();
        ownership.ownerNameOf(id).ifPresentOrElse(owner -> {
            Button release = new Button("Release " + id + " from " + owner,
                    click -> confirmation.then("Release " + id + " from " + owner, () -> {
                        String admin = currentAccount.get().map(a -> a.getUsername()).orElse("?");
                        if (ownership.release(id, admin)) {
                            Notification.show(id + " released");
                        }
                        found.removeAll();
                    }));
            release.addThemeVariants(ButtonVariant.LUMO_ERROR);
            found.add(new Paragraph(id + " belongs to " + owner + ", access "
                    + ownership.levelOf(id).caption()
                    + (keys.isEncrypted(id) ? ", encrypted." : ", plain.")), release);
        }, () -> found.add(new Paragraph(id + " is not owned by anyone.")));
    }
}
