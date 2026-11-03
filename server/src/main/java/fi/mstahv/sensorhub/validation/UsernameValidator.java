package fi.mstahv.sensorhub.validation;

import java.util.regex.Pattern;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks a username the way the account store will keep it. */
public class UsernameValidator implements ConstraintValidator<Username, String> {

    private static final Pattern ALLOWED = Pattern.compile(
            "[a-z0-9._-]{" + Username.MIN_LENGTH + "," + Username.MAX_LENGTH + "}");

    /** As the account store keeps it: stripped and lower-cased. */
    public static String normalise(String username) {
        return username.strip().toLowerCase(java.util.Locale.ROOT);
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        String normalised = normalise(value);
        // Empty is @NotBlank's question; see DeviceIdValidator.
        return normalised.isEmpty() || ALLOWED.matcher(normalised).matches();
    }
}
