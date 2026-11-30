package sg.hawkscc.platform.matches;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the fixtures API returns. Dates and times are in the club's time zone. */
public final class FixtureViews {

    private FixtureViews() {
    }

    /**
     * @param date               YYYY-MM-DD in the club's time zone
     * @param time               HH:mm in the club's time zone
     * @param status             scheduled, completed or cancelled
     * @param open               still takes availability answers (scheduled and not started)
     * @param outcome            won, lost, tied or no_result, once played
     * @param myAvailability     the caller's answer, if any
     * @param selectionPublished the team has been announced
     * @param mySelection        the caller's role in the announced team (player, captain, wicketkeeper,
     *                           twelfth), or null if not picked or not announced
     */
    public record Fixture(UUID id, String competition, String opponent, String venue, String venueNotes,
                          String mapUrl, Instant startsAt, String date, String time, String homeAway, String status,
                          boolean open, String outcome, String hawksScore, String opponentScore, String resultNote,
                          String cancelReason, Answer myAvailability, Counts counts, boolean selectionPublished,
                          String mySelection) {
    }

    /** @param status yes, maybe or no */
    public record Answer(String status, String note) {
    }

    /** Answers from active members. */
    public record Counts(int yes, int maybe, int no, int noAnswer) {
    }

    /** @param status null if they haven't answered; @param note admins and the member only */
    public record SquadMember(UUID memberId, String name, String status, String note) {
    }

    public record Selected(UUID memberId, String name, String role) {
    }

    /**
     * @param squad     every active member with their answer
     * @param selection the team: for members once announced; for admins also while a draft
     */
    public record FixtureDetail(Fixture fixture, List<SquadMember> squad, List<Selected> selection) {
    }
}
