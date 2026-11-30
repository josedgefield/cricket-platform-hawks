package sg.hawkscc.platform.identity;

import java.util.UUID;

/**
 * Published (inside the erasing transaction) when a member's personal data is erased. Modules
 * that keep personal data of their own (phones, calendar links…) delete it when they hear this.
 */
public record MemberErased(UUID clubId, UUID memberId) {
}
