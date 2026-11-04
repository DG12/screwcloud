package fi.mstahv.sensorhub.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import fi.mstahv.sensorhub.account.OneTimeCode.Purpose;
import fi.mstahv.sensorhub.account.OneTimeCodes;

/** A device identifier, or something shaped like an invitation or handover code. */
public class DeviceIdOrCodeValidator implements ConstraintValidator<DeviceIdOrCode, String> {

    private final DeviceIdValidator deviceIds = new DeviceIdValidator();

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return deviceIds.isValid(value, context) || isCode(value);
    }

    /** Invitations and handovers are the same length; either is worth trying. */
    public static boolean isCode(String value) {
        return OneTimeCodes.hasShapeOf(Purpose.SHARE, value)
                || OneTimeCodes.hasShapeOf(Purpose.HANDOVER, value);
    }
}
