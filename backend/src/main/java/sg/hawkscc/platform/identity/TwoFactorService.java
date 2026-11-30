package sg.hawkscc.platform.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;

/**
 * Turning two-step sign-in on and off (docs/03). Admins and superusers must have it, when
 * hawks.identity.require-two-factor-for-admins is on, before they can use admin features;
 * players may turn it on if they like.
 */
@Service
public class TwoFactorService {

    private static final int RECOVERY_CODES = 8;

    private final IdentityRepository repo;
    private final SecretBox box;
    private final TwoFactorCheck check;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;
    private final boolean requiredForAdmins;

    public TwoFactorService(IdentityRepository repo, SecretBox box, TwoFactorCheck check, AuditLog audit,
                            ClubContext club, TransactionTemplate tx,
                            @Value("${hawks.identity.require-two-factor-for-admins:true}") boolean requiredForAdmins) {
        this.repo = repo;
        this.box = box;
        this.check = check;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
        this.requiredForAdmins = requiredForAdmins;
    }

    /**
     * @param required       this member must have it (admins and superusers)
     * @param adminLocked    admin features are blocked in this session until the second step is done
     * @param recoveryCodesLeft unused recovery codes
     */
    public record Status(boolean enabled, boolean required, boolean adminLocked, int recoveryCodesLeft) {
    }

    /** @param secret to type into the app; @param uri an otpauth:// link that opens the app */
    public record Setup(String secret, String uri) {
    }

    public record RecoveryCodes(List<String> codes) {
    }

    public Status status(CurrentMember me) {
        var m = member(me.memberId());
        var tf = repo.twoFactor(me.memberId());
        return new Status(tf.enabled(), required(m.role()), me.adminLocked(), tf.enabled() ? repo.recoveryCodesLeft(me.memberId()) : 0);
    }

    public Setup startSetup(CurrentMember me) {
        var m = member(me.memberId());
        if (repo.twoFactor(me.memberId()).enabled()) {
            throw IdentityException.conflict("Two-step sign-in is already on.");
        }
        String secret = Totp.newSecret();
        repo.setPendingSecret(m.id(), box.seal(secret));
        return new Setup(group(secret), Totp.uri(club.current().name(), m.email(), secret));
    }

    /** Confirms the first code from the app, turns it on, and returns recovery codes (shown once). */
    public RecoveryCodes enable(CurrentMember me, String code) {
        var tf = repo.twoFactor(me.memberId());
        if (tf.enabled()) {
            throw IdentityException.conflict("Two-step sign-in is already on.");
        }
        if (tf.pendingSecret() == null) {
            throw IdentityException.badRequest("Start the setup first.");
        }
        long step = Totp.verify(box.open(tf.pendingSecret()), code, check.nowStep(), null);
        if (step < 0) {
            throw IdentityException.badRequest("That code isn't right. Check the app shows Hawks CC, and that your phone's time is set automatically.");
        }
        List<String> codes = new ArrayList<>();
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            String c = Totp.newSecret().substring(0, 10);
            codes.add(c.substring(0, 5) + "-" + c.substring(5));
            hashes.add(Tokens.hash(c));
        }
        tx.executeWithoutResult(s -> {
            repo.enableTwoFactor(me.memberId(), tf.pendingSecret(), step);
            repo.replaceRecoveryCodes(me.memberId(), hashes);
            // This device just proved it has the code, so it counts as fully signed in.
            repo.markSessionVerified(me.sessionId());
            audit.record(club.clubId(), me.memberId(), "member.two_factor_enabled", "member", me.memberId(), Map.of());
        });
        return new RecoveryCodes(codes);
    }

    public void disable(CurrentMember me, String code) {
        var m = member(me.memberId());
        if (required(m.role())) {
            throw IdentityException.forbidden("Admins and support must keep two-step sign-in on.");
        }
        if (!repo.twoFactor(me.memberId()).enabled()) {
            return;
        }
        if (!check.verify(me.memberId(), code)) {
            throw IdentityException.badRequest("That code isn't right.");
        }
        tx.executeWithoutResult(s -> {
            repo.disableTwoFactor(me.memberId());
            audit.record(club.clubId(), me.memberId(), "member.two_factor_disabled", "member", me.memberId(), Map.of());
        });
    }

    /**
     * For a member who lost their phone and recovery codes: superusers only. They are signed
     * out everywhere and set it up again at their next sign-in.
     */
    public void reset(CurrentMember actor, UUID memberId) {
        if (actor.role() != Role.SUPERUSER) {
            throw IdentityException.forbidden("Only support (a superuser) can reset two-step sign-in.");
        }
        if (actor.memberId().equals(memberId)) {
            throw IdentityException.forbidden("Use a recovery code, or ask another superuser.");
        }
        member(memberId);
        tx.executeWithoutResult(s -> {
            repo.disableTwoFactor(memberId);
            repo.revokeSessions(memberId, null);
            audit.record(club.clubId(), actor.memberId(), "member.two_factor_reset", "member", memberId, Map.of());
        });
    }

    boolean required(Role role) {
        return requiredForAdmins && role.atLeast(Role.ADMIN);
    }

    private IdentityRepository.MemberRow member(UUID id) {
        return repo.findMember(club.clubId(), id).orElseThrow(IdentityException::notFound);
    }

    /** "ABCDEFGH…" → "ABCD EFGH …", easier to type. */
    private static String group(String secret) {
        return String.join(" ", secret.split("(?<=\\G.{4})"));
    }
}
