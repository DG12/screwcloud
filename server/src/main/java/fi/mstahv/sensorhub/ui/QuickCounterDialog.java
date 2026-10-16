package fi.mstahv.sensorhub.ui;

import java.util.function.Consumer;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;

import org.vaadin.firitin.components.button.VButton;
import org.vaadin.firitin.form.BeanValidationForm;

import fi.mstahv.sensorhub.ui.HeatSumCounterForm.NewCounter;

/**
 * Starting a counter from the card, without going through the settings.
 *
 * <p>The meat goes up and the reader is at the card on their phone: what they want
 * is a name and a go. The settings popover has the same form, but between the
 * name, the bands, the alerts and the running counters it is the last thing in
 * it. This dialog has nothing else, and its fields are the settings form's own,
 * so the two cannot disagree about what a valid counter is.
 *
 * <p>The start time stays, because it is the one field the reader needs when the
 * counter comes to mind a day late — and it defaults to now, so it costs nothing
 * when it does not.
 */
class QuickCounterDialog extends Dialog {

    QuickCounterDialog(String sensorName, Consumer<NewCounter> onStart) {
        setHeaderTitle("Start a counter on " + sensorName);
        StartForm form = new StartForm(started -> {
            onStart.accept(started);
            close();
        });
        add(form);
        getFooter().add(new VButton("Cancel", this::close) {{
            addThemeVariants(ButtonVariant.TERTIARY);
        }}, form.getSaveButton());
        setWidth("min(24rem, 100%)");
    }

    /** Opens the dialog for the given sensor; the caller has nothing else to do with it. */
    static void open(String sensorName, Consumer<NewCounter> onStart) {
        new QuickCounterDialog(sensorName, onStart).open();
    }

    private static class StartForm extends BeanValidationForm<NewCounter> {

        private final TextField comment = new HeatSumCounterForm.CommentField() {{
            // A label in a dialog, where the placeholder would only repeat it.
            setLabel("What is hanging");
            setPlaceholder(null);
            setWidthFull();
        }};
        private final NumberField target = new HeatSumCounterForm.TargetField() {{
            setLabel("Target");
        }};
        private final DateTimePicker hungSince = new HeatSumCounterForm.HungSinceField() {{
            setWidthFull();
        }};

        StartForm(Consumer<NewCounter> onStart) {
            super(NewCounter.class);
            asSection();
            setSaveCaption("Start");
            setSavedHandler(started -> {
                if (!HeatSumCounterForm.refusedAsFuture(started, hungSince)) {
                    onStart.accept(started);
                }
            });
            // Nothing has to be typed: an unnamed counter at forty from now is a counter.
            setEntityWithEnabledSave(HeatSumCounterForm.blank());
        }

        @Override
        protected Component createContent() {
            return new Div(comment, target, hungSince, getClassLevelViolationsDisplay());
        }

        @Override
        protected Button createSaveButton() {
            Button start = super.createSaveButton();
            start.setIcon(VaadinIcon.PLAY.create());
            return start;
        }
    }
}
