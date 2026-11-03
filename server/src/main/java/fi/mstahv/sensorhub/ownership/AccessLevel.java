package fi.mstahv.sensorhub.ownership;

/**
 * How far a device's readings are shown. Chosen by its owner.
 *
 * <p>Light and Strong are only for an encrypted device: over a plain wire the
 * readings can be read by anybody between the device and the server, and anybody
 * can send under the identifier, so hiding them on the page would be a promise
 * the wire does not keep.
 */
public enum AccessLevel {

    /** The identifier is enough, as it always was. */
    OPEN("Open", "Anybody who knows the identifier sees the readings."),

    /**
     * Seen by the browsers of the owner's account and of the accounts it is shared
     * with. Accepting a share takes a passkey, once.
     */
    LIGHT("Light", "Only the browsers of your account and of the accounts you share it "
            + "with see the readings."),

    /**
     * As Light, and the readings are shown only in a session where a passkey has
     * been presented. Notifications say nothing that identifies the device.
     */
    STRONG("Strong", "As Light, and the readings show only after signing in with a "
            + "passkey. Notifications do not say which device they are about.");

    private final String caption;
    private final String description;

    AccessLevel(String caption, String description) {
        this.caption = caption;
        this.description = description;
    }

    public String caption() {
        return caption;
    }

    public String description() {
        return description;
    }

    /** Whether the device is restricted to accounts at all. */
    public boolean restricted() {
        return this != OPEN;
    }
}
