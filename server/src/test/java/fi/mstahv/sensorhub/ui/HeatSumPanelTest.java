package fi.mstahv.sensorhub.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.progressbar.ProgressBar;

import org.junit.jupiter.api.Test;

import fi.mstahv.sensorhub.alerts.HeatSum;
import fi.mstahv.sensorhub.store.HeatSumCounter;

/**
 * Counters on one card are told apart by colour, and the colour gives way to green
 * once a counter is done.
 */
class HeatSumPanelTest {

    private static final String BAR_COLOUR = "--vaadin-progress-bar-value-background";

    @Test
    void neighbouringCountersHaveTheirOwnColours() {
        HeatSumPanel panel = new HeatSumPanel(List.of(running("hirvi"), running("peura")), id -> { });

        String first = stripe(panel.getComponentAt(0));
        String second = stripe(panel.getComponentAt(1));

        assertNotNull(first);
        assertNotEquals(first, second, "two counters side by side must not share a colour");
    }

    @Test
    void aRunningBarIsInTheCountersColour() {
        HeatSumPanel panel = new HeatSumPanel(List.of(running("hirvi")), id -> { });

        Component row = panel.getComponentAt(0);
        assertEquals(stripe(row).replace("4px solid ", ""),
                bar(row).getStyle().get(BAR_COLOUR));
    }

    /*
       Green means done. A bar left in its counter's colour would override the
       success variant and hide the one change that says the target is behind it.
    */
    @Test
    void aReachedBarIsLeftToTurnGreen() {
        HeatSumPanel panel = new HeatSumPanel(List.of(progress("hirvi", 60.0)), id -> { });

        assertNull(bar(panel.getComponentAt(0)).getStyle().get(BAR_COLOUR));
    }

    private static HeatSumPanel.CounterProgress running(String name) {
        return progress(name, 10.0);
    }

    private static HeatSumPanel.CounterProgress progress(String name, double degreeDays) {
        return new HeatSumPanel.CounterProgress(
                new HeatSumCounter("DEV", "DHT", name, 40.0, Instant.now().minus(Duration.ofDays(1))),
                new HeatSum(degreeDays, Duration.ofDays(1), Optional.of(10.0)));
    }

    private static String stripe(Component row) {
        return row.getElement().getStyle().get("border-left");
    }

    private static ProgressBar bar(Component row) {
        return row.getChildren()
                .filter(ProgressBar.class::isInstance)
                .map(ProgressBar.class::cast)
                .findFirst().orElseThrow();
    }
}
