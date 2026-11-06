package fi.mstahv.sensorhub.ui;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.component.popover.PopoverVariant;
import com.vaadin.flow.dom.Style;

import org.vaadin.svgvis.SvgSparkLine;

import fi.mstahv.sensorhub.store.HistoryPoint;

/**
 * Temperature history as a curve that fits on a card.
 *
 * <p>The same instance stays in place and the data is swapped via
 * {@link #setHistory}, so an update creates no new components.
 *
 * <p>The x axis spans exactly the measurements that are drawn, and the two ends
 * are labelled with their timestamps. Those labels are what keep the curve
 * honest: without them a sensor that has been up for an hour would look the same
 * as one with a full day of history.
 *
 * <p>Other readings can be laid over the temperature — humidity, the air, the
 * battery — each as a line in its own colour and on a scale of its own. The
 * temperature's low and high stay at the left edge with their unit; every
 * overlay's low and high go to the right edge, side by side in their own
 * colours and with their units, so 800 ppm and 10 °C share a plot without
 * either flattening the other, and a third quantity is read off the same two
 * corners. The right edge has room for two or three; past that the numbers
 * crowd, and the card's table below is where they are read anyway.
 *
 * <p>A gap in the readings — the device was off, or out of reach — is drawn as
 * a gap, bridged by a faint dash, rather than as a confident curve across
 * hours nobody measured.
 *
 * <p>Pointing at the curve reads it: the component's crosshair reports where
 * along the axis the pointer is, and the nearest reading — its time and every
 * value it holds — is shown in a popover just above the curve, where the eye
 * already is; a notification at the foot of the page made a phone user look
 * away from what they had just tapped. One at a time, its text replaced as the
 * pointer moves, gone a few seconds after it stops. The
 * crosshair reports a tap and a click at once and a hover after a short pause,
 * so on a phone this is a tap and on a desk it is a hover.
 */
class TemperatureSparkLine extends SvgSparkLine {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 100;

    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter CLOCK_WITH_DATE =
            DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ROOT);

    /** The points on the curve, kept for the readout; the component keeps none. */
    private List<HistoryPoint> shown = List.of();

    /** The one readout, reused: moving the pointer changes its text, not its existence. */
    private final Readout readout = new Readout(this);

    TemperatureSparkLine() {
        super(WIDTH, HEIGHT);
        setWidthFull();
        setUnit(" °C");
        setShowGaps(true);
        setCrosshairListener(this::pointedAt);
    }

    void setHistory(List<HistoryPoint> history) {
        setHistory(history, List.of());
    }

    /**
     * @param extras the readings to lay over the temperature, in their own colours
     */
    void setHistory(List<HistoryPoint> history, Collection<ChartSeries> extras) {
        // Missing readings are dropped, otherwise the curve would jump to zero.
        List<HistoryPoint> measured = history.stream()
                .filter(point -> point.temperature() != null)
                .toList();

        /*
           A single point is not a curve: it would draw as one dot with two
           identical timestamps under it, which says less than showing nothing.
           The whole element is hidden, labels included.
        */
        if (measured.size() < 2) {
            setVisible(false);
            return;
        }

        setVisible(true);
        shown = measured;
        setData(measured.stream().map(HistoryPoint::at).toArray(Instant[]::new),
                measured.stream().mapToDouble(HistoryPoint::temperature).toArray());
        /*
           After setData, which starts the series list afresh, and before draw,
           which is what puts them on screen. Over the temperature's time span:
           the x axis is fixed by the first and last temperature, and a series
           drawn against its own first and last would slide along it.
        */
        setXRange(measured.getFirst().at(), measured.getLast().at());
        for (ChartSeries extra : extras) {
            overlay(history, extra);
        }
        clearXRange();

        /*
           The points are oldest first, which both the store and the sparkline's
           own x scaling already rely on: with no fixed x range it fits the axis
           to the first and last point. So these two labels are exactly the ends
           of the axis they are drawn under.
        */
        AxisLabels labels = axisLabels(measured.getFirst().at(), measured.getLast().at(),
                ClientTimeZone.get());
        setTimeScale(labels.start(), labels.end());

        /*
           draw() has to be called explicitly. setData only stores the data, and
           on an attached component draw() even clears it afterwards to save
           session memory. Without this call the curve would only ever update on
           the first attach.
        */
        draw();
    }

    /**
     * One extra series on a scale of its own. Two points at least, for the same
     * reason as the temperature itself: one is a dot, not a line.
     */
    private void overlay(List<HistoryPoint> history, ChartSeries extra) {
        List<DataPoint> points = history.stream()
                .filter(point -> extra.of(point) != null)
                .map(point -> DataPoint.of(point.at(), extra.of(point)))
                .toList();
        if (points.size() < 2) {
            return;
        }
        addSeriesWithOwnScale(points, extra.color(), extra.unit());
    }

    Readout readout() {
        return readout;
    }

    /** Where the pointer is, as a fraction of the axis; the nearest reading is shown. */
    void pointedAt(Double fraction) {
        nearest(shown, fraction).ifPresent(point ->
                readout.show(describe(point, Instant.now(), ClientTimeZone.get())));
    }

    /**
     * The reading pointed at, in a small bubble above the curve with an arrow
     * down to it.
     *
     * <p>Opened only from the server, never by the popover's own click, hover or
     * focus triggers: the crosshair already decides when there is something to
     * show, and a second opinion from the popover would open an empty bubble or
     * close a full one. It closes itself in the browser after a few seconds —
     * restarted by every new reading — so that the timer costs no round trip and
     * keeps no server thread; the browser tells the server it closed, which keeps
     * the next {@code setOpened(true)} meaningful.
     */
    static class Readout extends Popover {

        /** Long enough to read a line with four values, short enough not to linger. */
        static final int VISIBLE_MILLIS = 4000;

        private final Span text = new Span();

        Readout(TemperatureSparkLine curve) {
            setTarget(curve);
            setPosition(PopoverPosition.TOP);
            addThemeVariants(PopoverVariant.ARROW);
            setOpenOnClick(false);
            setOpenOnHover(false);
            setOpenOnFocus(false);
            setRole("status");
            text.getStyle()
                    .setFontSize("0.875rem")
                    .setMaxWidth("min(22rem, 80vw)")
                    .setDisplay(Style.Display.BLOCK);
            add(text);
        }

        void show(String reading) {
            text.setText(reading);
            setOpened(true);
            getElement().executeJs("""
                    clearTimeout(this.__readoutTimer);
                    this.__readoutTimer = setTimeout(() => this.opened = false, $0);""",
                    VISIBLE_MILLIS);
        }

        String text() {
            return text.getText();
        }
    }

    /**
     * The point closest in time to a fraction of the way along the axis, whose
     * ends are the first and last point — which is how the curve was drawn.
     */
    static Optional<HistoryPoint> nearest(List<HistoryPoint> points, double fraction) {
        if (points.size() < 2) {
            return Optional.empty();
        }
        long start = points.getFirst().at().toEpochMilli();
        long end = points.getLast().at().toEpochMilli();
        long pointed = start + Math.round(Math.max(0, Math.min(1, fraction)) * (end - start));
        HistoryPoint best = points.getFirst();
        for (HistoryPoint point : points) {
            if (Math.abs(point.at().toEpochMilli() - pointed)
                    < Math.abs(best.at().toEpochMilli() - pointed)) {
                best = point;
            }
        }
        return Optional.of(best);
    }

    /**
     * One reading in a line: when, the temperature, and whatever else the
     * sensor measured then, each named — "Humidity 73.9 % RH". The date only
     * when it is not today's, as on the axis.
     */
    static String describe(HistoryPoint point, Instant now, ZoneId zone) {
        DateTimeFormatter clock = localDate(point.at(), zone).equals(localDate(now, zone))
                ? CLOCK : CLOCK_WITH_DATE;
        StringBuilder text = new StringBuilder(clock.format(point.at().atZone(zone)))
                .append(" · ").append(Readings.format(point.temperature(), "%.1f °C"));
        for (ChartSeries series : ChartSeries.values()) {
            Double value = series.of(point);
            if (value != null) {
                text.append(" · ").append(series.label()).append(' ').append(series.format(value));
            }
        }
        return text.toString();
    }

    /** The two texts drawn under the ends of the axis. */
    record AxisLabels(String start, String end) {
    }

    /**
     * @param zone the zone the times are rendered in — the reader's, not the
     *        server's, so that "different days" also means different days to them
     */
    static AxisLabels axisLabels(Instant first, Instant last, ZoneId zone) {
        /*
           The date is shown only when the two ends fall on different days.
           Within one day it is noise, and the labels are drawn at font size 10
           in a 400 unit wide viewBox — there is room for a clock time at each
           end, not for much more.
        */
        DateTimeFormatter format = localDate(first, zone).equals(localDate(last, zone))
                ? CLOCK
                : CLOCK_WITH_DATE;
        return new AxisLabels(format.format(first.atZone(zone)), format.format(last.atZone(zone)));
    }

    private static LocalDate localDate(Instant at, ZoneId zone) {
        return at.atZone(zone).toLocalDate();
    }
}
