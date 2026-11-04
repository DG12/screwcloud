package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.vaadin.browserless.BrowserlessUIContext;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.notification.Notification;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import fi.mstahv.sensorhub.firmware.FirmwareBuilds;

/**
 * On a development server without arduino-cli the firmware page can still show
 * its form, says it is for testing, and runs the checks a build would.
 */
@UiTest
@TestPropertySource(properties = {
        "sensorhub.firmware.form-without-toolchain=true",
        "sensorhub.firmware.arduino-cli=/nonexistent/arduino-cli"
})
class FirmwareFormWithoutToolchainTest {

    @Test
    void theFormIsShownWithAWarning(@Autowired BrowserlessUIContext ui,
                                    @Autowired FirmwareBuilds builds) {
        assertFalse(builds.isAvailable(), "the premise: no toolchain here");

        open(ui);

        String text = ((Component) ui.getCurrentView()).getElement().getTextRecursively();
        assertTrue(text.contains("Testing only"), text);
        assertFalse(text.contains("Not available on this server"), text);
        assertTrue(notifications(ui).stream().anyMatch(t -> t.contains("testing only")));
    }

    @Test
    void submittingRunsTheChecksAndBuildsNothing(@Autowired BrowserlessUIContext ui) {
        open(ui);

        ui.findTextField().withLabel("WiFi network").setValue("net");
        ui.find(com.vaadin.flow.component.textfield.PasswordField.class).single().setValue("password1");
        ui.findTextField().withLabel("Device ID").setValue("TEST");
        ui.findButton().withText("Build").click();

        assertTrue(notifications(ui).stream().anyMatch(t -> t.contains("a real server would build now")),
                notifications(ui).toString());
    }

    private static void open(BrowserlessUIContext ui) {
        ui.navigate(FirmwareBuildView.class);
        Browser.answerAsFirstVisit(ui.getUI());
    }

    private static List<String> notifications(BrowserlessUIContext ui) {
        ui.getUI().getInternals().getStateTree().runExecutionsBeforeClientResponse();
        return Slots.deepFindAll(ui.getUI(), Notification.class).stream()
                .map(n -> n.getElement().getProperty("text"))
                .toList();
    }
}
