package sg.hawkscc.platform.identity;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Checks a second-step code: the 6 digits from the authenticator app (each works once), or one
 * of the member's recovery codes. Five wrong codes pause checks for that member for 15 minutes.
 */
@Component
class TwoFactorCheck {

    private final IdentityRepository repo;
    private final SecretBox box;
    private final Clock clock;
    private final AttemptLimiter failures;

    TwoFactorCheck(IdentityRepository repo, SecretBox box, Clock clock) {
        this.repo = repo;
        this.box = box;
        this.clock = clock;
        this.failures = new AttemptLimiter(5, Duration.ofMinutes(15), clock);
    }

    long nowStep() {
        return Totp.step(clock.instant().getEpochSecond());
    }

    /** True if the code is right (and is now used up). */
    boolean verify(UUID memberId, String code) {
        String key = memberId.toString();
        if (failures.blocked(key)) {
            throw new IdentityException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong codes. Wait 15 minutes and try again.");
        }
        var tf = repo.twoFactor(memberId);
        String given = code == null ? "" : code.strip();
        if (tf.enabled() && tf.secret() != null) {
            long step = Totp.verify(box.open(tf.secret()), given, nowStep(), tf.lastStep());
            if (step >= 0 && repo.useStep(memberId, step)) {
                failures.reset(key);
                return true;
            }
            String recovery = normaliseRecoveryCode(given);
            if (recovery != null && repo.useRecoveryCode(memberId, Tokens.hash(recovery))) {
                failures.reset(key);
                return true;
            }
        }
        failures.record(key);
        return false;
    }

    /** "abcde-fghij" → "ABCDEFGHIJ"; null if it can't be a recovery code. */
    static String normaliseRecoveryCode(String code) {
        String s = code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return s.length() == 10 ? s : null;
    }
}
