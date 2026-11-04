package fi.mstahv.sensorhub.account;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.account.OneTimeCode.Purpose;

/**
 * Short codes that carry a decision from one screen to another.
 *
 * <p>Three errands use them: linking a browser to an account, inviting somebody
 * to a device, and handing a device over. In each, one person has a screen that
 * knows something and another screen (theirs or somebody else's) that should
 * learn it, and a code read off one and typed into the other is the least
 * machinery that does it.
 *
 * <h2>How long, and why</h2>
 *
 * <ul>
 * <li><b>Linking a browser</b>: 8 characters, 10 minutes. Both screens are in
 * front of the same person, so the code only has to survive being typed.
 * <li><b>An invitation</b>: 10 characters, a week. It is sent to somebody who
 * may not read it today.
 * <li><b>A handover</b>: 10 characters, a day — the two people may not be at a
 * computer at the same time, but a device should not be up for grabs for long.
 * </ul>
 *
 * <p>The characters are those of the device identifiers' alphabet (see
 * {@code DeviceIdSuggester}): no {@code I}, {@code O}, {@code 0} or {@code 1},
 * because these are read off one screen and typed on another. 32 symbols is 5
 * bits each, so 40 bits for the short code and 50 for the long ones — far beyond
 * what anybody guesses through a web form in a lifetime of the code.
 *
 * <h2>Only a hash is kept</h2>
 *
 * <p>A code that still works is a credential. Storing its SHA-256 instead means
 * a copy of the database — a backup, a dump attached to a bug report — contains
 * nothing that can be typed. No salt is needed: the codes are random and long
 * enough that there is no dictionary to precompute.
 */
@Service
public class OneTimeCodes {

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final OneTimeCodeRepository repository;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    OneTimeCodes(OneTimeCodeRepository repository) {
        this(repository, Clock.systemUTC());
    }

    OneTimeCodes(OneTimeCodeRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** How long a code of this purpose works. */
    public static Duration lifetime(Purpose purpose) {
        return switch (purpose) {
            case LINK_BROWSER -> Duration.ofMinutes(10);
            case SHARE -> Duration.ofDays(7);
            case HANDOVER -> Duration.ofDays(1);
        };
    }

    static int length(Purpose purpose) {
        return purpose == Purpose.LINK_BROWSER ? 8 : 10;
    }

    /**
     * Makes a code and remembers its hash.
     *
     * @return the code itself, the only time it exists in clear
     */
    @Transactional
    public String issue(Purpose purpose, Long accountId, String deviceId) {
        String code = generate(length(purpose));
        repository.save(new OneTimeCode(purpose, accountId, deviceId, hash(code),
                clock.instant().plus(lifetime(purpose))));
        return code;
    }

    /**
     * Uses a code up: returns what it was for and forgets it, so it works once.
     *
     * <p>Empty for a code that never existed, has expired or is for another
     * purpose — one answer for all three, so the form cannot be used to learn
     * which codes exist.
     */
    @Transactional
    public Optional<OneTimeCode> redeem(Purpose purpose, String typed) {
        if (typed == null || typed.isBlank()) {
            return Optional.empty();
        }
        Optional<OneTimeCode> found = repository.findByCodeHash(hash(normalise(typed)))
                .filter(code -> code.getPurpose() == purpose)
                .filter(code -> code.getExpiresAt().isAfter(clock.instant()));
        found.ifPresent(repository::delete);
        return found;
    }

    /** Withdraws the codes of one purpose that concern a device, e.g. a cancelled handover. */
    @Transactional
    public void withdraw(Purpose purpose, String deviceId) {
        repository.deleteAll(repository.findByPurposeAndDeviceId(purpose, deviceId));
    }

    /** Whether a handover or an invitation for the device is waiting. */
    @Transactional(readOnly = true)
    public Optional<Instant> pending(Purpose purpose, String deviceId) {
        Instant now = clock.instant();
        return repository.findByPurposeAndDeviceId(purpose, deviceId).stream()
                .map(OneTimeCode::getExpiresAt)
                .filter(expires -> expires.isAfter(now))
                .max(Instant::compareTo);
    }

    @Scheduled(fixedDelay = 1, timeUnit = java.util.concurrent.TimeUnit.HOURS)
    @Transactional
    public void sweep() {
        repository.deleteExpired(clock.instant());
    }

    /**
     * As it is hashed: the code's own characters, whatever case and spacing it
     * was typed with. Dashes and spaces are what people put in to read a long
     * code in groups.
     */
    static String normalise(String typed) {
        return typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    /**
     * Whether what was typed has the shape of a code for this purpose: the right
     * number of the alphabet's characters, in any case and grouping. Says nothing
     * about whether such a code was ever issued.
     */
    public static boolean hasShapeOf(Purpose purpose, String typed) {
        if (typed == null) {
            return false;
        }
        String code = normalise(typed);
        return code.length() == length(purpose)
                && code.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
    }

    static String hash(String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every JVM has SHA-256", impossible);
        }
    }

    private String generate(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
