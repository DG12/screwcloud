package fi.mstahv.sensorhub.ownership;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.account.AccountClient;
import fi.mstahv.sensorhub.account.Accounts;
import fi.mstahv.sensorhub.store.ClientDeviceStore;

/**
 * The front page's device list, as a person sees it rather than a browser.
 *
 * <p>A browser without an account has a list of its own, as it always had. A
 * browser that belongs to an account shares one list with the account's other
 * browsers: a device added on the phone is on the laptop too, and one hidden on
 * the laptop is gone from the phone. The username is what ties them together.
 *
 * <p>Still stored per browser — each browser's alert switches are its own — and
 * kept equal by writing every change to all of them, plus {@link Ownership}
 * bringing a browser up to date when it is recognised as the account's.
 */
@Service
public class DeviceLists {

    private final ClientDeviceStore clientDevices;
    private final Accounts accounts;

    DeviceLists(ClientDeviceStore clientDevices, Accounts accounts) {
        this.clientDevices = clientDevices;
        this.accounts = accounts;
    }

    /**
     * Adds a device to the browser's list, and to its account's other browsers.
     *
     * @return the normalised identifier
     * @throws jakarta.validation.ConstraintViolationException for an identifier
     *         that cannot exist, as {@link ClientDeviceStore#add} does
     */
    @Transactional
    public String add(String clientId, String deviceId) {
        String added = clientDevices.add(clientId, deviceId);
        siblingsOf(clientId).forEach(sibling -> clientDevices.add(sibling, added));
        return added;
    }

    /** Takes a device off the browser's list, and off its account's other browsers. */
    @Transactional
    public void remove(String clientId, String deviceId) {
        clientDevices.remove(clientId, deviceId);
        siblingsOf(clientId).forEach(sibling -> clientDevices.remove(sibling, deviceId));
    }

    /** The other browsers of the account this one belongs to; none for a browser of its own. */
    private List<String> siblingsOf(String clientId) {
        return accounts.accountOf(clientId)
                .map(accounts::browsersOf)
                .orElse(List.of()).stream()
                .map(AccountClient::getClientId)
                .filter(sibling -> !sibling.equals(clientId))
                .toList();
    }
}
