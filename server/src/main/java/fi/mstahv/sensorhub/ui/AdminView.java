package fi.mstahv.sensorhub.ui;

import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;

import com.flowingcode.vaadin.addons.relativetime.RelativeTime;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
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
import com.vaadin.flow.theme.aura.Aura;

import org.vaadin.firitin.layouts.NavigationView;

import jakarta.annotation.security.RolesAllowed;

import fi.mstahv.sensorhub.account.CurrentAccount;
import fi.mstahv.sensorhub.admin.SystemOverview;
import fi.mstahv.sensorhub.admin.SystemOverview.DeviceRow;
import fi.mstahv.sensorhub.keys.DeviceKeys;
import fi.mstahv.sensorhub.ownership.Ownership;
import fi.mstahv.sensorhub.validation.DeviceId;

/**
 * The administrator's page: how the installation is doing, every device it
 * knows, and releasing a device whose owner can no longer sign in.
 *
 * <p>Administrators are named in the server's configuration, not granted here,
 * and this page needs a passkey in the session like the Strong level does.
 * Nothing on it is a reading: when a device last reported, not what it said.
 *
 * <p>Releasing looks a device up first and says whose it is before offering the
 * button, so that a typo releases nothing, and asks for the passkey again before
 * releasing, see {@link PasskeyConfirmation}. Picking a device in the list looks
 * it up.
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
    private final SystemOverview overview;

    private final Statistics statistics = new Statistics();
    private final ServerSection server = new ServerSection();
    private final Devices devices = new Devices();
    private final Release release = new Release();

    public AdminView(Ownership ownership, DeviceKeys keys, CurrentAccount currentAccount,
                     PasskeyConfirmation confirmation, SystemOverview overview) {
        super("Administration", AccountView.class, "Account");
        this.ownership = ownership;
        this.keys = keys;
        this.currentAccount = currentAccount;
        this.confirmation = confirmation;
        this.overview = overview;
        add(statistics, server, devices, release);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        // The role comes with the session; the passkey mark is what proves it is still the person.
        if (!currentAccount.isAdministrator()) {
            event.forwardTo(SignInView.class);
            return;
        }
        refresh();
    }

    private void refresh() {
        statistics.show(overview.statistics(Instant.now()));
        server.show(overview.server());
        devices.setItems(overview.devices());
    }

    /** The totals, as a row of tiles that wraps on a phone. */
    private static class Statistics extends Section {

        private final Tiles tiles = new Tiles();

        Statistics() {
            add(new SectionHeading("Totals"), tiles);
        }

        void show(SystemOverview.Statistics totals) {
            tiles.removeAll();
            tiles.add(new Tile(count(totals.devices()), "devices",
                            count(totals.devicesReportingToday()) + " reported in the last day"),
                    new Tile(count(totals.samples()), "readings stored", null),
                    new Tile(count(totals.accounts()), "accounts", null),
                    new Tile(count(totals.browsers()), "browsers", "seen within the retention time"),
                    new Tile(bytes(totals.databaseBytes()), "database", null));
        }
    }

    /**
     * The process and the machine it runs on. CPU load is a moment's, so it
     * has a button to look again; the rest of the page follows along.
     */
    private class ServerSection extends Section {

        private final Tiles tiles = new Tiles();

        ServerSection() {
            add(new SectionHeading("Server"), tiles, new Button("Refresh", click -> refresh()));
        }

        void show(SystemOverview.Server now) {
            tiles.removeAll();
            tiles.add(new Tile(percent(now.processCpu()), "CPU, this server",
                            now.processors() + " processor" + (now.processors() == 1 ? "" : "s")),
                    new Tile(percent(now.systemCpu()), "CPU, whole machine", null),
                    new Tile(bytes(now.heapUsed()), "Java heap in use",
                            "of " + bytes(now.heapMax()) + " at most"),
                    new Tile(now.memoryTotal() < 0 ? "–"
                                    : bytes(now.memoryTotal() - now.memoryFree()),
                            "memory in use, whole machine",
                            now.memoryTotal() < 0 ? null : "of " + bytes(now.memoryTotal())),
                    new Tile(uptime(now.uptime()), "up", null));
        }
    }

    /** "12 %", or a dash where the platform cannot say. */
    static String percent(double load) {
        return load < 0 || Double.isNaN(load) ? "–" : Math.round(load * 100) + " %";
    }

    /** "3 d 4 h", "5 h 12 min", "7 min". */
    static String uptime(java.time.Duration up) {
        if (up.toDays() > 0) {
            return up.toDays() + " d " + up.toHoursPart() + " h";
        }
        if (up.toHours() > 0) {
            return up.toHours() + " h " + up.toMinutesPart() + " min";
        }
        return up.toMinutes() + " min";
    }

    /** A row of {@link Tile}s that wraps on a narrow screen. */
    static class Tiles extends Div {
        Tiles() {
            getStyle().setDisplay(com.vaadin.flow.dom.Style.Display.FLEX)
                    .setFlexWrap(com.vaadin.flow.dom.Style.FlexWrap.WRAP)
                    .setGap("var(--vaadin-gap-m)");
        }
    }

    /** One number, what it counts, and optionally a line more. */
    static class Tile extends Div {
        Tile(String value, String label, String detail) {
            Span number = new Span(value);
            number.getStyle().setFontSize("1.5rem").setFontWeight("600").setDisplay(
                    com.vaadin.flow.dom.Style.Display.BLOCK);
            add(number, new SecondaryText(label));
            if (detail != null) {
                Div more = new Div(new SecondaryText(detail));
                add(more);
            }
            getStyle().setPadding("var(--vaadin-padding-m)")
                    .setBorder("1px solid var(--vaadin-border-color-secondary)")
                    .setBorderRadius("var(--vaadin-radius-l)")
                    .setMinWidth("9rem");
        }
    }

    /** Every device, most recently heard from first; picking one looks it up below. */
    private class Devices extends Section {

        private final DeviceGrid grid = new DeviceGrid();

        Devices() {
            add(new SectionHeading("Devices"), grid);
        }

        void setItems(java.util.List<DeviceRow> rows) {
            grid.setItems(rows);
            // A short list without a scrollbar of its own; a long one in a box.
            grid.setAllRowsVisible(rows.size() <= 15);
            if (rows.size() > 15) {
                grid.setHeight("32rem");
            }
        }
    }

    private class DeviceGrid extends Grid<DeviceRow> {
        DeviceGrid() {
            addColumn(DeviceRow::deviceId).setHeader("ID").setSortable(true).setAutoWidth(true)
                    .setFlexGrow(0);
            addColumn(row -> row.name() == null ? "" : row.name()).setHeader("Name")
                    .setSortable(true);
            addColumn(row -> row.owner() == null ? "" : row.owner()).setHeader("Owner")
                    .setSortable(true);
            addColumn(AdminView::access).setHeader("Access").setSortable(true);
            addComponentColumn(row -> row.lastReading() == null
                    ? new SecondaryText("never") : new RelativeTime(row.lastReading()))
                    .setHeader("Last reading")
                    .setComparator(Comparator.comparing(DeviceRow::lastReading,
                            Comparator.nullsFirst(Comparator.naturalOrder())));
            addColumn(row -> count(row.samples())).setHeader("Readings")
                    .setComparator(Comparator.comparingLong(DeviceRow::samples))
                    .setTextAlign(com.vaadin.flow.component.grid.ColumnTextAlign.END);
            addColumn(DeviceRow::browsers).setHeader("On lists").setSortable(true)
                    .setTextAlign(com.vaadin.flow.component.grid.ColumnTextAlign.END);
            asSingleSelect().addValueChangeListener(change -> {
                if (change.getValue() != null) {
                    release.lookUp(change.getValue().deviceId());
                }
            });
        }
    }

    /** "Strong, encrypted"; "Open" for a device nobody owns. */
    static String access(DeviceRow row) {
        String level = row.accessLevel() == null ? "Open"
                : row.accessLevel().charAt(0) + row.accessLevel().substring(1).toLowerCase(Locale.ROOT);
        return row.encrypted() ? level + ", encrypted" : level;
    }

    /** For a device whose owner has lost every passkey. */
    private class Release extends Section {

        private final TextField deviceId = new TextField("Device ID");
        private final Section found = new Section();

        Release() {
            deviceId.setMaxLength(DeviceId.MAX_LENGTH);
            deviceId.setWidth("8rem");
            Button look = new Button("Look up", click -> lookUp(deviceId.getValue()));
            add(new SectionHeading("Release a device"),
                    new Hint("For a device whose owner has lost every passkey. Releasing removes its "
                            + "owner, its shares and its keys and makes it Open; its readings and "
                            + "settings stay. Its encrypted packets are refused until somebody builds "
                            + "for the ID again, and whoever does becomes its owner."),
                    new HorizontalLayout(FlexComponent.Alignment.BASELINE, deviceId, look), found);
        }

        void lookUp(String typed) {
            String id = typed.strip().toUpperCase(Locale.ROOT);
            deviceId.setValue(id);
            found.removeAll();
            ownership.ownerNameOf(id).ifPresentOrElse(owner -> {
                Button releaseButton = new Button("Release " + id + " from " + owner,
                        click -> confirmation.then("Release " + id + " from " + owner, () -> {
                            String admin = currentAccount.get().map(a -> a.getUsername()).orElse("?");
                            if (ownership.release(id, admin)) {
                                Notification.show(id + " released");
                            }
                            found.removeAll();
                            refresh();
                        }));
                releaseButton.addThemeVariants(ButtonVariant.LUMO_ERROR);
                found.add(new Paragraph(id + " belongs to " + owner + ", access "
                        + ownership.levelOf(id).caption()
                        + (keys.isEncrypted(id) ? ", encrypted." : ", plain.")), releaseButton);
            }, () -> found.add(new Paragraph(id + " is not owned by anyone.")));
        }
    }

    static String count(long value) {
        return String.format(Locale.ROOT, "%,d", value).replace(',', ' ');
    }

    /** "1.4 GB": the database size, in the unit that reads naturally. */
    static String bytes(long value) {
        String[] units = {"B", "kB", "MB", "GB", "TB"};
        double size = value;
        int unit = 0;
        while (size >= 1000 && unit < units.length - 1) {
            size /= 1000;
            unit++;
        }
        return unit == 0 ? value + " B" : String.format(Locale.ROOT, "%.1f %s", size, units[unit]);
    }
}
