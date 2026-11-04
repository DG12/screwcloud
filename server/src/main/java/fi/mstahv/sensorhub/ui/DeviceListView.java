package fi.mstahv.sensorhub.ui;


import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.theme.aura.Aura;

import jakarta.validation.constraints.NotBlank;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.alerts.ConnectionMonitor;
import fi.mstahv.sensorhub.ownership.DeviceAccess;
import fi.mstahv.sensorhub.alerts.WebPushService;
import fi.mstahv.sensorhub.store.ClientActivityStore;
import fi.mstahv.sensorhub.store.ClientDeviceStore;
import fi.mstahv.sensorhub.store.DeviceSettingsStore;
import fi.mstahv.sensorhub.store.MeasurementStore;
import fi.mstahv.sensorhub.updates.DeviceUpdates;
import fi.mstahv.sensorhub.ownership.DeviceLists;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.validation.DeviceIdOrCode;
import fi.mstahv.sensorhub.validation.DeviceIdOrCodeValidator;
import org.vaadin.firitin.form.BeanValidationForm;

/**
 * Front page: the browser's own devices and adding a new one by identifier.
 *
 * <p>The device list is per browser, identified by a random token in
 * localStorage rather than by logging in. Several people can therefore share one
 * server without user accounts, each seeing their own devices.
 *
 * <p>The token is only read from the browser after attach, so the list is built
 * in a callback rather than in the constructor.
 *
 * <p>Three regions, in that order: the devices, adding one, and the settings that
 * belong to this browser. Content first, occasional action next, configuration last
 * — and the heading sits with the thing it names.
 */
@Route("")
@AnonymousAllowed
@PageTitle("ScrewCloud")
@StyleSheet(Aura.STYLESHEET)
// After Aura, because it sets the tokens Aura reads. See the file.
@StyleSheet("/styles/sunset-glass.css")
public class DeviceListView extends VerticalLayout {

    private final MeasurementStore measurements;
    private final ClientDeviceStore clientDevices;
    private final ClientActivityStore activity;
    private final DeviceSettingsStore deviceSettings;
    private final ConnectionMonitor connections;
    private final DeviceUpdates updates;

    private final NotificationSwitch notifications;
    private final AccountLink account;
    private final DeviceAccess access;
    private final CurrentAccount currentAccount;
    private final Ownership ownership;
    private final PasskeyConfirmation confirmation;
    private final DeviceLists deviceLists;
    /*
       A plain element with a grid in the stylesheet, replacing a wrapping row.
       The difference shows at every width at once: grid's auto-fill decides how
       many cards fit and stretches them to fill the row, so a phone gets one
       full-width card — like the sensor cards on the device view — and a desktop
       gets a filled row instead of fixed-width cards with a gap trailing after
       them. The wrapping row needed a hand-computed breakpoint to fake the phone
       half of that, and had no answer to the desktop half.
    */
    private final Div deviceCards = new Div();
    private final Span emptyState = new SecondaryText("No devices yet — add one below.");

    private String clientId;

    /**
     * The only thing this page asks for, and the rules about it.
     *
     * <p>A device identifier — the {@code @DeviceId} the store's {@code add} and
     * every table holding an identifier carry — or a code somebody gave the
     * reader with a device: an invitation, or a handover. One field for both,
     * because both mean "put this device on my list", and a reader holding a code
     * should not have to know there is an account page to take it to. Written
     * here as a constraint so that the field says what it takes while it is being
     * typed, instead of a toast saying it afterwards.
     */
    record NewDevice(@NotBlank(message = "Give a device ID or a code") @DeviceIdOrCode String deviceId) {
    }

    public DeviceListView(MeasurementStore measurements, ClientDeviceStore clientDevices,
                          ClientActivityStore activity, DeviceSettingsStore deviceSettings,
                          WebPushService webPush, ConnectionMonitor connections,
                          DeviceUpdates updates, Accounts accounts, CurrentAccount currentAccount,
                          DeviceAccess access, Ownership ownership,
                          PasskeyConfirmation confirmation, DeviceLists deviceLists) {
        this.measurements = measurements;
        this.clientDevices = clientDevices;
        this.activity = activity;
        this.deviceSettings = deviceSettings;
        this.connections = connections;
        this.updates = updates;
        this.notifications = new NotificationSwitch(webPush, () -> clientId);
        this.account = new AccountLink(accounts, currentAccount);
        this.access = access;
        this.currentAccount = currentAccount;
        this.ownership = ownership;
        this.confirmation = confirmation;
        this.deviceLists = deviceLists;
        // The grid itself is in the stylesheet; see "The front page's device cards".
        deviceCards.addClassName("device-grid");

        /*
           A floor rather than a fixed height: a view the exact height of the viewport
           ends there, and its bottom padding with it, so anything past one screenful
           finishes flush against the end of the document. See DashboardView.
        */
        setMinHeight("100%");
        /*
           Full width and left aligned, like the measurement view. A centred column
           left a wide left margin with an empty half beside it, and it made the
           whole page jump sideways when navigating to a device. The cards wrap
           across whatever width there is, which is what the wrapping layout is for;
           the blocks of text carry their own limits.
        */

        /*
           Three regions, in the order they are needed: what you have, how to add
           more, and how this browser is configured.

           The previous order had the heading, then the add form, then the
           notification switch, and only then the devices — so "Devices" headed a
           form, and a per-browser setting sat in the middle of the content. The
           switch was moved up there to stop it hiding under a screenful of cards;
           the fix for that is a section of its own, not a place in the queue.
        */
        add(new BrandHeader(),
                new Devices(),
                new AddDevice(),
                new BrowserSettings());
    }

    /**
     * The content: the heading and the devices it heads, with nothing in between.
     *
     * <p>A {@code <section>}, because that is what it is — this element and its two
     * siblings below are the page's outline, and the document should say so rather
     * than showing three anonymous layout divs. The space between a section's
     * pieces comes from the stylesheet, which is where a document's rhythm belongs.
     */
    private class Devices extends Section {
        Devices() {
            add(new SectionHeading("Devices"), emptyState, deviceCards);
        }
    }

    /**
     * The occasional action, below the list it adds to. It is the only thing to do
     * on a first visit, which is what the empty state points at.
     *
     * <p>A bound form rather than a field and a click listener. The difference the
     * reader sees: an identifier that cannot exist is refused at the field, while
     * they are typing it and with the reason under it, instead of being accepted by
     * a button that then produces a toast.
     */
    private class AddDevice extends BeanValidationForm<NewDevice> {

        /*
           Named after the record's component, which is how FormBinder finds it. It
           lives here rather than on the view for the same reason: the binder
           reflects over the fields of the component it is given.
        */
        private final TextField deviceId = new TextField();

        AddDevice() {
            super(NewDevice.class);
            // One section of the page, not the page.
            asSection();

            deviceId.setPlaceholder("Device ID or code");
            /*
               By hand, unlike the other forms here: @DeviceId is a constraint of
               this application's own, and the binder only passes on the ones whose
               meaning a field can state exactly. @Size would say it — but that same
               annotation sizes the columns these identifiers are stored in, which
               are wider.
            */
            deviceId.setMaxLength(DeviceIdOrCode.MAX_LENGTH);
            deviceId.setWidth("12rem");

            setSaveCaption("Add");
            setSavedHandler(this::add);
            setEntity(new NewDevice(""));
        }

        private void add(NewDevice device) {
            if (clientId == null) {
                return;  // the token has not come back from the browser yet
            }
            if (DeviceIdOrCodeValidator.isCode(device.deviceId())) {
                useCode(device.deviceId());
                return;
            }
            String added = deviceLists.add(clientId, device.deviceId());
            /*
               A picture, so the new card is not the one blank thing on a page
               somebody is seeing for the first time. Chosen from what this
               browser's other devices already show, and never over one the
               device already has — see DefaultFeaturedImage.
            */
            DefaultFeaturedImage.assignIfMissing(added, clientDevices.devicesFor(clientId),
                    deviceSettings);
            // Ready for the next one, and the Add button disabled until there is one.
            setEntity(new NewDevice(""));
            Notification.show("Device %s added".formatted(added));
            refresh();
        }

        /**
         * An invitation or a handover, redeemed for the signed-in account, after
         * its passkey confirms it. The device then is on this browser's list —
         * and every other browser of the account — by {@link Ownership}'s doing.
         */
        private void useCode(String typed) {
            Long signedIn = currentAccount.id().orElse(null);
            if (signedIn == null) {
                deviceId.setInvalid(true);
                deviceId.setErrorMessage("A code is for an account: sign in or create one "
                        + "above, then enter the code here.");
                return;
            }
            confirmation.then("Use the code " + typed.strip(), () ->
                    ownership.redeem(signedIn, typed).ifPresentOrElse(redeemed -> {
                        setEntity(new NewDevice(""));
                        // In case this browser is not (yet) one of the account's.
                        deviceLists.add(clientId, redeemed.deviceId());
                        if (redeemed.nowOwner()) {
                            /*
                               The previous owner downloaded a firmware image with
                               the current key in it. A rebuild issues a new one.
                            */
                            Notification.show(redeemed.deviceId() + " is yours now. Build its "
                                    + "firmware again with encryption to give it a key the "
                                    + "previous owner never had.", 10000, Notification.Position.MIDDLE);
                        } else {
                            Notification.show(redeemed.deviceId() + " is shared with you");
                        }
                        refresh();
                    }, () -> {
                        deviceId.setInvalid(true);
                        deviceId.setErrorMessage("That code does not work. It may have been used "
                                + "or expired.");
                    }));
        }

        @Override
        protected Component createContent() {
            HorizontalLayout form = new HorizontalLayout(deviceId, getSaveButton());
            form.setAlignItems(Alignment.BASELINE);

            /*
               The explanation goes under the row rather than into the field's helper
               text, which is as wide as the field and broke the sentence across two
               lines mid-phrase.
            */
            /*
               The build link sits under the form rather than beside it: adding a
               device you already have is the common errand, and building one is
               the answer to "I do not have a device yet", which is a different
               sentence and belongs after the first.
            */
            RouterLink build = new RouterLink("Build firmware for a new device",
                    FirmwareBuildView.class);

            return new Section(new SectionHeading("Add a device"), form,
                    new Hint("The same 4 characters as DEVICE_ID in config.h — or the code "
                            + "somebody gave you to share or hand over a device."),
                    build);
        }
    }

    /**
     * Settings that belong to whoever is looking, last: configuration rather than
     * content, with no reason to compete with the devices.
     *
     * <p>Headed "Your settings" rather than "This browser". The distinction the old
     * wording was reaching for — that these live in this browser rather than in an
     * account — is true but not what a reader is looking for in a heading; the switch
     * itself says where they apply.
     */
    private class BrowserSettings extends Section {
        BrowserSettings() {
            add(new SectionHeading("Your settings"), notifications, account);
        }
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        /*
           Any device, not one: this page shows several, and a device reporting for
           the first time is exactly the case where there is no identifier here to
           have subscribed to. The subscription ends with the page, so there is
           nothing to undo in onDetach.
        */
        updates.forEveryDevice(this, this::refresh);

        /*
           Held rather than read from the event inside the callback: the answer
           can arrive after the reader has already moved on to another page, and
           a detached event no longer knows its UI.
        */
        UI ui = attachEvent.getUI();
        ClientId.resolve(ui, resolved -> {
            clientId = resolved;
            // The visit on the record: this is what keeps the retention sweep
            // from one day forgetting a browser that still comes here.
            activity.seen(resolved);
            account.show(resolved);
            refresh();
            // Needs the token, and asks the browser for the real state of its
            // subscription rather than trusting this server's table.
            notifications.refresh(ui);
        });
    }

    /*
       The list is rebuilt from scratch. Unlike the measurement view this only
       happens on a user action rather than on a timer, so reusing components
       would buy nothing here.
    */
    private void refresh() {
        deviceCards.removeAll();
        var devices = clientDevices.devicesFor(clientId);
        emptyState.setVisible(devices.isEmpty());
        var viewer = new DeviceAccess.Viewer(clientId, currentAccount.id().orElse(null));
        devices.forEach(deviceId -> deviceCards.add(new DeviceLinkCard(
                deviceId,
                deviceSettings.displayNameFor(deviceId),
                deviceSettings.imageUrlFor(deviceId),
                measurements.findLatest(deviceId),
                connections.activityOf(deviceId),
                clientDevices.isSilenceAlertEnabled(clientId, deviceId),
                enabled -> {
                    clientDevices.setSilenceAlert(clientId, deviceId, enabled);
                    Notification.show(enabled
                            ? "You will be notified if %s stops reporting".formatted(deviceId)
                            : "Silence alerts for %s are off".formatted(deviceId));
                },
                () -> {
                    deviceLists.remove(clientId, deviceId);
                    refresh();
                },
                lockedReason(access.check(deviceId, viewer)))));
    }

    /** What a card says instead of readings it may not show; null when it may. */
    static String lockedReason(DeviceAccess.Answer answer) {
        return switch (answer) {
            case ALLOWED -> null;
            case SIGN_IN -> "Sign in with a passkey to see the readings";
            case DENIED -> "Shown only to the accounts it is shared with";
        };
    }
}
