package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEvent;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.HasUrlParameter;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.theme.aura.Aura;

import jakarta.validation.constraints.Size;

import org.vaadin.firitin.form.BeanValidationForm;
import org.vaadin.firitin.layouts.Column;
import org.vaadin.firitin.layouts.NavigationView;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.ownership.DeviceAccess;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.store.DeviceSettingsStore;

/**
 * One device's own settings: the identifier as it is, the name it goes by
 * here, and the featured image on its card.
 *
 * <p>The identifier is four characters because it travels in a UDP packet and a
 * {@code config.h}; the name is for the person reading this UI, who is looking
 * for their cabin rather than for {@code LAHT}. The screen shows both, because
 * the identifier is what connects the friendly name back to the hardware — it
 * stays visible even while a name replaces it everywhere else. The image is
 * the same thought one step further: a device sits in a building, and a
 * picture of one is recognised at a glance, before any word is read.
 *
 * <p>A view of its own rather than a popover, reached from the pencil in the
 * measurement view's header. Everything here is a fact about the device, not a
 * per-browser preference (the same reasoning as sensor names in
 * {@link fi.mstahv.sensorhub.store.SensorSettingsStore}), so everyone watching
 * the device sees what is chosen here.
 *
 * <p>Saving returns to the measurements: this screen is an errand, not a place.
 */
@Route("device-settings")
@AnonymousAllowed
@StyleSheet(Aura.STYLESHEET)
// After Aura, because it sets the tokens Aura reads. See the file.
@StyleSheet("/styles/sunset-glass.css")
public class DeviceSettingsView extends NavigationView
        implements HasUrlParameter<String>, HasDynamicTitle {

    /**
     * What the form collects. The rules — the lengths — match the columns the
     * values end up in, and the binder carries them onto the fields. The image
     * is its URL, null for none; which kind of URL it is (a bundled painting,
     * the user's own address) is {@link FeaturedImageField}'s business.
     */
    record Settings(@Size(max = 64) String name, @Size(max = 512) String imageUrl) {
    }

    private final DeviceSettingsStore settings;
    private final DeviceAccess access;
    private final CurrentAccount currentAccount;
    private final Ownership ownership;
    private final Accounts accounts;
    private final DeviceKeys keys;
    private final PasskeyConfirmation confirmation;
    private final SecondaryText identifier = new SecondaryText();
    private final SecondaryText owner = new SecondaryText();
    private final SettingsForm form = new SettingsForm();
    private final Section ownerPanel = new Section();

    private String deviceId;

    public DeviceSettingsView(DeviceSettingsStore settings, DeviceAccess access,
                              CurrentAccount currentAccount, Ownership ownership,
                              Accounts accounts, DeviceKeys keys,
                              PasskeyConfirmation confirmation) {
        /*
           Up from here is the device's measurements, a parameterised route — the
           parameter reaches the arrow in setParameter, where the URL hands it
           over; until then the arrow points at the route without one.
        */
        super("Device settings", DashboardView.class, "Measurements");
        this.settings = settings;
        this.access = access;
        this.currentAccount = currentAccount;
        this.ownership = ownership;
        this.accounts = accounts;
        this.keys = keys;
        this.confirmation = confirmation;
        add(identifier, owner, form, ownerPanel);
    }

    /**
     * The settings are the device's, so they are for those who may see it: an
     * Open device's for anybody, as before, and a restricted one's for the
     * accounts it admits. Anybody else is sent to the device's page, which says
     * why. Until the browser has said who it is, a restricted device's form stays
     * hidden.
     */
    private void decide(String clientId) {
        Long signedIn = currentAccount.id().orElse(null);
        boolean restricted = ownership.levelOf(deviceId).restricted();
        if (restricted && clientId == null && signedIn == null) {
            form.setVisible(false);
            return;
        }
        if (!access.allowed(deviceId, new DeviceAccess.Viewer(clientId, signedIn))) {
            getUI().ifPresent(ui -> ui.navigate(DashboardView.class, deviceId));
            return;
        }
        form.setVisible(true);
        ownerPanel.removeAll();
        var ownerId = ownership.ownerOf(deviceId);
        owner.setText(ownership.ownerNameOf(deviceId)
                .map(name -> "Owned by " + name + (keys.isEncrypted(deviceId) ? " · encrypted" : ""))
                .orElse(""));
        if (ownerId.isPresent() && ownerId.get().equals(signedIn)) {
            ownerPanel.add(new DeviceOwnerPanel(ownership, accounts, keys, confirmation, signedIn,
                    deviceId));
        }
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        decide(null);
        ClientId.resolve(attachEvent.getUI(), this::decide);
    }

    @Override
    public void setParameter(BeforeEvent event, String deviceId) {
        this.deviceId = deviceId;
        setBackTarget(DashboardView.class, deviceId);
        identifier.setText("Device ID: " + deviceId);
        form.name.setPlaceholder(deviceId);
        form.name.setHelperText("Empty = show the identifier " + deviceId);
        /*
           Enabled from the start: what is on screen is what is stored, so it is
           already a valid thing to save — and clearing a field back to empty
           is itself a change worth saving.
        */
        form.setEntityWithEnabledSave(new Settings(
                settings.nameFor(deviceId),
                settings.imageUrlFor(deviceId)));
    }

    @Override
    public String getPageTitle() {
        return deviceId != null ? deviceId + " settings · ScrewCloud" : "ScrewCloud";
    }

    private class SettingsForm extends BeanValidationForm<Settings> {

        /* Named after the record's components, which is how FormBinder finds them. */
        private final TextField name = new TextField("Name");
        private final FeaturedImageField imageUrl = new FeaturedImageField("Featured image");

        SettingsForm() {
            super(Settings.class);
            // One section of the page, not the page.
            asSection();

            setSaveCaption("Save");
            setSavedHandler(this::save);
        }

        private void save(Settings values) {
            settings.rename(deviceId, values.name());
            settings.setImageUrl(deviceId, values.imageUrl());
            Notification.show("Saved");
            // Back to the measurements: the errand is done.
            getUI().ifPresent(ui -> ui.navigate(DashboardView.class, deviceId));
        }

        @Override
        protected Component createContent() {
            /*
               The field's width is the length of a name, not of the screen: full
               width on a desktop made a 64-character rule look like an invitation
               to write a sentence.
            */
            name.setWidth("min(20rem, 100%)");
            return new Column(name, imageUrl, getSaveButton());
        }
    }
}
