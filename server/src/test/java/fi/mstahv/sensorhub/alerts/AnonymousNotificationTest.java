package fi.mstahv.sensorhub.alerts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import fi.mstahv.sensorhub.ownership.DeviceAccess;
import fi.mstahv.sensorhub.store.AlertSubscriptionStore;
import fi.mstahv.sensorhub.store.PushSubscription;

/**
 * Every alert goes through {@link WebPushService#sendAbout}, which is where a
 * device's access level decides who hears about it and in what words.
 */
class AnonymousNotificationTest {

    private final DeviceAccess access = mock(DeviceAccess.class);
    private final WebPushService webPush = spy(new WebPushService(
            mock(AlertSubscriptionStore.class), access, "", "", ""));
    private final PushSubscription subscription = mock(PushSubscription.class);

    @Test
    void aStrongDevicesNotificationDoesNotSayWhichDeviceItIsAbout() {
        when(subscription.getClientId()).thenReturn("browser");
        when(access.mayNotify("SAUN", "browser")).thenReturn(true);
        when(access.anonymousNotifications("SAUN")).thenReturn(true);

        webPush.sendAbout("SAUN", subscription, "Sauna is not reporting", "Nothing for 2 h");

        verify(webPush).send(subscription, WebPushService.ANONYMOUS_TITLE, WebPushService.ANONYMOUS_BODY);
    }

    @Test
    void aBrowserTheLevelDoesNotAdmitHearsNothing() {
        when(subscription.getClientId()).thenReturn("stranger");
        when(access.mayNotify("SAUN", "stranger")).thenReturn(false);

        webPush.sendAbout("SAUN", subscription, "Sauna is ready", "80 °C");

        verify(webPush, never()).send(any(), anyString(), anyString());
    }

    @Test
    void anOpenDevicesNotificationIsAsItWas() {
        when(subscription.getClientId()).thenReturn("browser");
        when(access.mayNotify("SAUN", "browser")).thenReturn(true);
        when(access.anonymousNotifications("SAUN")).thenReturn(false);

        webPush.sendAbout("SAUN", subscription, "Sauna is ready", "80 °C");

        verify(webPush).send(subscription, "Sauna is ready", "80 °C");
    }
}
