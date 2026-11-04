package fi.mstahv.sensorhub.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * What the front page's one field takes: a {@link DeviceId}, or a code that
 * brings a device with it — an invitation or a handover.
 *
 * <p>The two cannot be mistaken for each other: an identifier is at most four
 * characters, these codes ten. Null and blank are left to {@code @NotBlank}.
 */
@Documented
@Constraint(validatedBy = DeviceIdOrCodeValidator.class)
@Target({ElementType.METHOD, ElementType.FIELD, ElementType.ANNOTATION_TYPE,
        ElementType.CONSTRUCTOR, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface DeviceIdOrCode {

    /** Room for a code typed in groups, "ABCD EFGH JK". */
    int MAX_LENGTH = 14;

    String message() default "A device ID is 1 to 4 letters or digits; a code is 10 characters";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
