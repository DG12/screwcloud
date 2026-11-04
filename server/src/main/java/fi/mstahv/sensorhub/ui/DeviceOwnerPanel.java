package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Section;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.textfield.TextField;

import org.vaadin.firitin.layouts.Column;

import com.flowingcode.vaadin.addons.relativetime.RelativeTime;

import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.account.OneTimeCode;
import fi.mstahv.sensorhub.account.OneTimeCodes;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.ownership.AccessLevel;
import fi.mstahv.sensorhub.ownership.DeviceGrant;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.validation.Username;

/**
 * What only a device's owner sees in its settings: who may see it, who it is
 * shared with, and handing it to somebody else.
 *
 * <p>Three sections in the order they are reached for. The level first, because
 * it is the question the other two answer details of; then the shares, which
 * mean something only above Open; and the handover last, because it is the one
 * that cannot be taken back.
 *
 * <p>Whatever widens who sees the device — a level change either way, a share,
 * an invitation, a handover — asks for the passkey again first, see
 * {@link PasskeyConfirmation}. Narrowing it — withdrawing a share, cancelling a
 * handover — does not: an intruder at an open laptop gains nothing by it.
 */
class DeviceOwnerPanel extends Section {

    private final Ownership ownership;
    private final Accounts accounts;
    private final DeviceKeys keys;
    private final PasskeyConfirmation confirmation;
    private final Long ownerId;
    private final String deviceId;

    DeviceOwnerPanel(Ownership ownership, Accounts accounts, DeviceKeys keys,
                     PasskeyConfirmation confirmation, Long ownerId, String deviceId) {
        this.ownership = ownership;
        this.accounts = accounts;
        this.keys = keys;
        this.confirmation = confirmation;
        this.ownerId = ownerId;
        this.deviceId = deviceId;
        add(new Level(), new Shares(), new Handover());
    }

    /**
     * The access level. A restricted level is offered only for an encrypted
     * device, and raising it says beforehand how many browsers lose the device.
     */
    private class Level extends Section {

        private final RadioButtonGroup<AccessLevel> level = new RadioButtonGroup<>("Who sees the readings");
        private final Hint consequence = new Hint("");
        private final Button apply = new Button("Change");

        Level() {
            level.setItems(AccessLevel.values());
            level.setItemLabelGenerator(choice -> choice.caption() + " — " + choice.description());
            level.addThemeName("vertical");
            level.setValue(ownership.levelOf(deviceId));
            boolean encrypted = keys.isEncrypted(deviceId);
            level.setItemEnabledProvider(choice -> encrypted || !choice.restricted());
            level.addValueChangeListener(change -> explain());
            /*
               Lowering is the dangerous direction, raising the one that cuts
               browsers off; either is the owner's decision, so both ask.
            */
            apply.addClickListener(click -> confirmation.then(
                    "Change who sees " + deviceId + " to " + level.getValue().caption(), this::change));
            add(new SectionHeading("Access"), level, consequence, apply);
            if (!encrypted) {
                add(new Hint(keys.awaitsFirstSealedPacket(deviceId)
                        ? "Light and Strong become available once the encrypted firmware has "
                                + "sent its first reading."
                        : "Light and Strong need an encrypted device: build its firmware again "
                                + "with encryption on."));
            }
            explain();
        }

        private void explain() {
            AccessLevel chosen = level.getValue();
            boolean changed = chosen != null && chosen != ownership.levelOf(deviceId);
            apply.setEnabled(changed);
            int losing = changed && chosen.restricted() ? ownership.browsersNotAdmitted(deviceId) : 0;
            consequence.setText(losing == 0 ? ""
                    : losing + " browser(s) outside your account and its shares will lose this "
                            + "device from their lists, with their alerts.");
        }

        private void change() {
            try {
                int removed = ownership.setLevel(ownerId, deviceId, level.getValue());
                Notification.show("Access is now " + level.getValue().caption()
                        + (removed > 0 ? "; " + removed + " browser(s) lost the device" : ""));
            } catch (Ownership.NotEncrypted plain) {
                Notification.show("Only an encrypted device can be restricted.");
                level.setValue(ownership.levelOf(deviceId));
            }
            explain();
        }
    }

    /**
     * Who the device is shared with: by username, at once onto the recipient's
     * device list, or by an invitation code for somebody without an account yet.
     */
    private class Shares extends Section {

        private final Column rows = new Column();
        private final TextField username = new TextField("Share with a username");
        private final Column invitation = new Column();

        Shares() {
            username.setMaxLength(Username.MAX_LENGTH);
            Button share = new Button("Share", click -> {
                if (!username.getValue().isBlank()) {
                    confirmation.then("Share " + deviceId + " with " + username.getValue().strip(),
                            this::share);
                }
            });
            Button invite = new Button("Make an invitation code",
                    click -> confirmation.then("Make an invitation code for " + deviceId, this::invite));
            HorizontalLayout byName = new HorizontalLayout(FlexComponent.Alignment.BASELINE, username, share);
            add(new SectionHeading("Shared with"),
                    new Hint("Matters at Light and Strong: the accounts here see the readings too. "
                            + "Sharing by username puts the device on their list right away; "
                            + "they can hide it or leave the share."),
                    rows, byName, invite, invitation);
            refresh();
        }

        void refresh() {
            rows.removeAll();
            var shares = ownership.sharesOf(ownerId, deviceId);
            if (shares.isEmpty()) {
                rows.add(new SecondaryText("Nobody yet."));
            }
            for (DeviceGrant grant : shares) {
                String name = accounts.find(grant.getAccountId()).map(a -> a.getUsername()).orElse("?");
                Button withdraw = new Button("Stop sharing", click -> {
                    ownership.withdraw(ownerId, deviceId, grant.getAccountId());
                    refresh();
                });
                withdraw.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_SMALL);
                rows.add(new HorizontalLayout(FlexComponent.Alignment.BASELINE, new Span(name),
                        new SecondaryText("since"), new RelativeTime(grant.getAcceptedAt()), withdraw));
            }
        }

        private void share() {
            String name = username.getValue();
            if (name.isBlank()) {
                return;
            }
            ownership.shareWith(ownerId, deviceId, name);
            username.clear();
            /*
               The same sentence whether the name exists or not, so this form
               cannot be used to find out who has an account here.
            */
            Notification.show("If " + name.strip() + " has an account, the device is now on "
                    + "their device list.");
            refresh();
        }

        private void invite() {
            String code = ownership.invite(ownerId, deviceId);
            invitation.removeAll();
            invitation.add(new CodeText(code), new Hint("Give this to the person to share with. "
                    + "Signed in, they enter it where devices are added on the front page, within "
                    + OneTimeCodes.lifetime(OneTimeCode.Purpose.SHARE).toDays()
                    + " days. It works once."));
        }
    }

    /**
     * Handing the device to another account — a cottage sold, a sensor given away.
     *
     * <p>The level stays as it is; the shares go, because who sees the device
     * becomes the new owner's decision. The new owner is told to rebuild, since
     * the firmware image the previous owner downloaded holds the current key.
     */
    private class Handover extends Section {

        private final Column state = new Column();

        Handover() {
            add(new SectionHeading("Hand over"),
                    new Hint("Makes another account the owner. Signed in, they enter the code "
                            + "where devices are added on the front page. You lose the device and "
                            + "its shares end."),
                    state);
            refresh();
        }

        void refresh() {
            state.removeAll();
            ownership.handoverPending(deviceId).ifPresentOrElse(
                    until -> {
                        Button cancel = new Button("Cancel the handover", click -> {
                            ownership.cancelHandover(ownerId, deviceId);
                            refresh();
                        });
                        state.add(new SecondaryText("A handover code is waiting, until "
                                + TimeText.dayAndTime(until) + "."), cancel);
                    },
                    () -> state.add(new Button("Make a handover code", click -> confirmation.then(
                            "Make a code that hands " + deviceId + " to another account",
                            this::start))));
        }

        private void start() {
            String code = ownership.startHandover(ownerId, deviceId);
            refresh();
            state.addComponentAsFirst(new CodeText(code));
        }
    }

    /** A code to be read off this screen: large, and in groups of four. */
    static class CodeText extends Span {
        CodeText(String code) {
            super(AccountView.group(code));
            getStyle().setFontSize("1.5rem").setFontWeight("600");
        }
    }
}
