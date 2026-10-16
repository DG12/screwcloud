package fi.mstahv.sensorhub.ui;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.badge.BadgeVariant;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.component.progressbar.ProgressBarVariant;
import com.vaadin.flow.server.Command;

import org.vaadin.firitin.components.button.DeleteButton;
import org.vaadin.firitin.layouts.Column;
import org.vaadin.firitin.util.style.VaadinCssProps;
import fi.mstahv.sensorhub.alerts.HeatSum;
import fi.mstahv.sensorhub.alerts.Elapsed;
import fi.mstahv.sensorhub.store.HeatSumCounter;

/**
 * The degree-day counters running on one sensor, on its card.
 *
 * <p>Visible rather than behind a section, because a counter that has to be opened
 * to be seen is a counter nobody checks. Hidden entirely when there are none, so a
 * sensor that is just measuring a room stays as plain as it was.
 *
 * <p>Each counter shows what it is, how far it has come, and when it will be done.
 * The forecast is the interesting part — the sum alone does not answer "should I be
 * there on Saturday".
 *
 * <p>Reaching the target does not stop a counter. The meat is still hanging until
 * somebody takes it down, and the sum it has reached by then is the number they
 * want written down — so the sum keeps climbing past the target, and the card
 * says so in a way that cannot be missed: a badge, a bar turned green, and the
 * overshoot spelled out. Stopping is the reader's act: from the counter itself,
 * behind a confirmation, because taking the meat down is when the reader is
 * standing in front of the card — not when they want to dig into the settings.
 */
class HeatSumPanel extends Column {

    /**
     * How the progress and the forecast are worked out for one counter. Kept as a
     * record so the card can be built from data rather than from a store.
     *
     * @param counter what is being counted
     * @param sum where it has got to
     */
    record CounterProgress(HeatSumCounter counter, HeatSum sum) {
    }

    HeatSumPanel(List<CounterProgress> counters, Consumer<Long> onStop) {
        /*
           Room against the neighbours, without indenting the content: the counters
           sit in a card between reading lines that stack tight, and a running
           counter is a different thing from a reading — the margin says so. Margin
           rather than padding, because the space belongs outside this component;
           and here rather than on the card, because only the card with counters
           needs it. Gone with the panel when there are none: setVisible is
           display:none, and a margin needs a box to hang on.
        */
        getStyle().set("margin-block", "var(--vaadin-gap-s)");
        // Air between the counters, so two boxes never touch and read as one.
        getStyle().setGap(VaadinCssProps.GAP_S.var());

        setVisible(!counters.isEmpty());
        for (int i = 0; i < counters.size(); i++) {
            add(new CounterRow(counters.get(i), ACCENTS[i % ACCENTS.length], onStop));
        }
    }

    /*
       One colour per counter, so that two pieces of meat hanging side by side
       are told apart by more than their names: two stacks of name, bar and
       forecast in the same grey read as one long block. By position rather than
       by id, because ids are shared by every sensor and two counters on the same
       card could land on the same colour. Green is left out — it is what the bar
       turns when the target is reached, and a counter should not look done before
       it is. The fallbacks are for a theme other than Aura.
    */
    private static final String[] ACCENTS = {
            "var(--aura-blue, #2563eb)",
            "var(--aura-purple, #9333ea)",
            "var(--aura-orange, #ea580c)",
            "var(--aura-yellow, #ca8a04)",
    };

    private static class CounterRow extends Div {

        CounterRow(CounterProgress progress, String accent, Consumer<Long> onStop) {
            /*
               A Div has no width of its own, and the Column above aligns its
               children flex-start — so without this the row shrinks to its text
               and takes the progress bar with it. The bar's length against the
               card is the reading, so the row spans the card.
            */
            setWidthFull();

            /*
               A box of its own: a stripe of the counter's colour down the leading
               edge, and a faint wash of the same colour behind it. The wash is
               mixed against transparent so it works on the card's glass in both
               schemes; the stripe is what still tells them apart if it does not.
            */
            getStyle()
                    .setBorderLeft("4px solid " + accent)
                    .setBackground("color-mix(in srgb, " + accent + " 10%, transparent)")
                    .setBorderRadius(VaadinCssProps.RADIUS_M.var())
                    .setPadding(VaadinCssProps.PADDING_S.var())
                    .setBoxSizing(com.vaadin.flow.dom.Style.BoxSizing.BORDER_BOX);

            HeatSumCounter counter = progress.counter();
            HeatSum sum = progress.sum();
            double target = counter.getTarget();

            add(new Header(
                    new Label("%s · %s / %s °Cd".formatted(
                            counter.describe(), format(sum.degreeDays()), format(target))),
                    new StopButton(counter, sum, () -> onStop.accept(counter.getId()))));

            /*
               The bar is the reading at a glance, and it stops at the target: a bar
               that kept filling past its end would need a second scale nobody
               has. Past the target it turns green, and the badge beside it says by
               how much — the number that keeps moving lives in the label above.
            */
            ProgressBar bar = new ProgressBar(0, target, Math.min(sum.degreeDays(), target));
            if (sum.reached(target)) {
                bar.addThemeVariants(ProgressBarVariant.LUMO_SUCCESS);
                add(new TargetReached(sum.degreeDays() - target));
            } else {
                // The bar in the counter's own colour while it runs; green once done.
                bar.getStyle().set("--vaadin-progress-bar-value-background", accent);
            }
            add(bar);

            add(new Forecast(sum, target));
        }

        /**
         * The one thing on the card that must not be missed: the target is behind
         * this counter, and everything it adds from here on is extra hanging time.
         * A badge rather than a line of text, because a line of text is what the
         * forecast under the bar already is, and this is a different kind of fact.
         */
        private static class TargetReached extends Badge {
            TargetReached(double over) {
                setText(over < 0.05
                        ? "Target reached"
                        : "Target reached · %s °Cd over".formatted(format(over)));
                addThemeVariants(BadgeVariant.SUCCESS);
                // Room on both sides: off the sum above, off the bar below.
                getStyle().setMarginTop("var(--vaadin-gap-xs)");
                getStyle().setMarginBottom("var(--vaadin-gap-xs)");
            }
        }

        /**
         * The name and sum on the left, the way to stop the counter on the right,
         * on one line: the button belongs to this counter and nothing else, and
         * sitting next to its name is what says so.
         */
        private static class Header extends Div {
            Header(Label label, StopButton stop) {
                super(label, stop);
                getStyle()
                        .setDisplay(com.vaadin.flow.dom.Style.Display.FLEX)
                        .setAlignItems(com.vaadin.flow.dom.Style.AlignItems.CENTER)
                        .setGap(VaadinCssProps.GAP_S.var());
                label.getStyle().setFlexGrow("1");
            }
        }

        /**
         * Stopping the counter, behind a question. A tap on a dashboard is easily
         * a mistake, and a stopped counter cannot be resumed — so the dialog asks,
         * and gives the final sum while it does: that is the number the reader
         * wants written down, and after the stop it is gone from the card.
         */
        private static class StopButton extends DeleteButton {
            StopButton(HeatSumCounter counter, HeatSum sum, Command onStop) {
                super(onStop);
                addThemeVariants(ButtonVariant.TERTIARY);
                setAriaLabel("Stop this counter");
                setTooltipText("Stop this counter");
                setConfirmationPrompt("Stop \"%s\"?".formatted(counter.describe()));
                setConfirmationDescription(
                        "It ends at %s °Cd. A stopped counter cannot be resumed."
                                .formatted(format(sum.degreeDays())));
                setOkText("Stop");
            }
        }

        /**
         * The counter's name and sum. A block, so that whatever follows — the
         * badge when the target is behind, the bar otherwise — starts a line of
         * its own instead of running on from the sum as if it were part of it.
         */
        private static class Label extends Span {
            Label(String text) {
                super(text);
                getStyle().setDisplay(com.vaadin.flow.dom.Style.Display.BLOCK);
                // The name leads the box, so it carries the weight of a heading.
                getStyle().setFontWeight(com.vaadin.flow.dom.Style.FontWeight.BOLD);
            }
        }

        /**
         * What is left, in the terms the reader thinks in: a date and time when it
         * will be done, not a number of degree-days.
         */
        private static class Forecast extends SecondaryText {
            Forecast(HeatSum sum, double target) {
                super(describe(sum, target));
            }

            private static String describe(HeatSum sum, double target) {
                if (sum.reached(target)) {
                    /*
                       Still counting, and said so: a reader who sees "Ready" and a
                       sum that moved since yesterday would wonder which to believe.
                       Both are true, and the sentence has room for both.
                    */
                    return "Past the target and still counting — stop the counter "
                            + "when it comes down";
                }
                Optional<Duration> remaining = sum.remaining(target);
                if (remaining.isPresent()) {
                    String estimate = "About %s left, done %s".formatted(
                            Elapsed.approximate(remaining.get()), completion(remaining.get()));
                    /*
                       A counter younger than the device's send interval has no
                       readings of its own yet, so this came from the current
                       temperature alone. Saying so is the difference between a
                       number the reader can lean on and one they cannot.
                    */
                    return sum.provisional()
                            ? estimate + " — from the current temperature, sharpens as it runs"
                            : estimate;
                }
                /*
                   Two different reasons for having no forecast, and saying the wrong
                   one is how this read "below freezing" in a warm room: an empty rate
                   means no readings yet, a rate of zero means the shed is frozen.
                */
                if (sum.recentRate().isEmpty()) {
                    return "Waiting for the first reading";
                }
                return "Not accumulating — below freezing";
            }

            private static String completion(Duration remaining) {
                Instant done = Instant.now().plus(remaining);
                return TimeText.dayAndTime(done);
            }
        }
    }

    private static String format(double degreeDays) {
        return String.format(Locale.ROOT, "%.1f", degreeDays);
    }
}
