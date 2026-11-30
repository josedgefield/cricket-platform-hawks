package sg.hawkscc.platform.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * A member as the API shows them. {@code manageable} says whether the person asking may change
 * this member (admins manage players; superusers manage everyone but themselves' role/status).
 * {@code inviteEmailError} is set when the last invite email couldn't be sent.
 * {@code inviteLink} is only set in the answer to the request that created the link (invite,
 * resend, or fixing an invited member's email), so the admin can also send it themselves, e.g.
 * over WhatsApp. Only a hash of the link is stored, so it can't be shown again later.
 */
public record MemberView(UUID id, String email, String displayName, String phone, String role, String status,
                         UUID playerId, Instant invitedAt, Instant inviteSentAt, String inviteEmailError,
                         Instant lastSignInAt, boolean manageable, String inviteLink) {

    static MemberView of(IdentityRepository.MemberRow m, boolean manageable) {
        return new MemberView(m.id(), m.email(), m.displayName(), m.phone(), m.role().code(), m.status().code(),
                m.playerId(), m.createdAt(), m.inviteSentAt(), m.lastEmailError(), m.lastSignInAt(), manageable, null);
    }

    MemberView withInviteLink(String link) {
        return new MemberView(id, email, displayName, phone, role, status, playerId, invitedAt, inviteSentAt,
                inviteEmailError, lastSignInAt, manageable, link);
    }
}
