package fi.mstahv.sensorhub.ui;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.dom.Style;

import fi.mstahv.sensorhub.protocol.DeviceMeasurement;

/**
 * How the latest packet travelled: a padlock and "encrypted" when it was sealed
 * with the device's key, an open one and "not encrypted" when anyone on the way
 * could have read it — or written it — and the protocol version either way.
 *
 * <p>Judged from the packet itself rather than from whether the device has a
 * key, so it describes what actually arrived: a device whose encrypted firmware
 * has been built but not yet flashed still says "not encrypted", which is true.
 * Readings stored before the version was recorded say nothing at all.
 */
class PacketSecurity extends Span {

    PacketSecurity(DeviceMeasurement packet) {
        Integer version = packet.protocolVersion();
        if (version == null) {
            setVisible(false);
            return;
        }
        boolean sealed = packet.sealed();
        Icon lock = (sealed ? VaadinIcon.LOCK : VaadinIcon.UNLOCK).create();
        lock.setSize("0.9em");
        lock.getStyle().setMarginRight("0.2em");
        add(lock, new Span("%s · protocol v%d".formatted(sealed ? "encrypted" : "not encrypted", version)));
        setTitle(sealed
                ? "The latest packet was encrypted and signed with this device's own key."
                : "The latest packet travelled as plain text. Build the firmware with encryption "
                        + "to seal it.");
        getStyle().setWhiteSpace(Style.WhiteSpace.NOWRAP);
    }
}
