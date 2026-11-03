package fi.mstahv.sensorhub.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * An account's username: 3 to 32 letters, digits, dots, dashes or underscores.
 *
 * <p>Checked as it will be stored, like {@link DeviceId}: stripped and lower-cased,
 * because {@code Matti} and {@code matti} must not become two accounts that a
 * person sharing a device with "matti" has to tell apart. The restricted
 * alphabet is for the same reader — a name typed from memory into a share form
 * should not depend on how somebody else's keyboard composes an accent.
 *
 * <p>Null and blank are left to {@code @NotBlank}, as the package documents.
 */
@Documented
@Constraint(validatedBy = UsernameValidator.class)
@Target({ElementType.METHOD, ElementType.FIELD, ElementType.ANNOTATION_TYPE,
        ElementType.CONSTRUCTOR, ElementType.PARAMETER, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Username {

    int MIN_LENGTH = 3;
    int MAX_LENGTH = 32;

    String message() default "A username is 3 to 32 letters, digits, dots, dashes or underscores";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
