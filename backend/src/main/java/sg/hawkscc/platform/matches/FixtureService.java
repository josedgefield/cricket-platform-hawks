package sg.hawkscc.platform.matches;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.Role;
import sg.hawkscc.platform.matches.FixtureRepository.Details;
import sg.hawkscc.platform.matches.FixtureRepository.FixtureRow;
import sg.hawkscc.platform.notify.PushService;
import sg.hawkscc.platform.notify.Topic;

/**
 * Fixtures and results, each member's availability, and the selected team (docs/07). Admins
 * enter fixtures, results and the team; every member answers for themselves. Times are entered
 * and shown in the club's time zone.
 */
@Service
public class FixtureService {

    private static final Set<String> HOME_AWAY = Set.of("home", "away", "neutral");
    private static final Set<String> ANSWERS = Set.of("yes", "maybe", "no");
    private static final Set<String> OUTCOMES = Set.of("won", "lost", "tied", "no_result");
    private static final Set<String> ROLES = Set.of("player", "captain", "wicketkeeper", "twelfth");
    private static final int MAX_SELECTED = 16;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final FixtureRepository repo;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ZoneId zone;
    private final PushService push;

    public FixtureService(FixtureRepository repo, AuditLog audit, ClubContext club, TransactionTemplate tx,
                          Clock clock, @Value("${hawks.timezone:Asia/Singapore}") String zone, PushService push) {
        this.push = push;
        this.repo = repo;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    /** @param date and time are in the club's time zone */
    public record FixtureDetails(String competition, String opponent, String venue, String venueNotes, String mapUrl,
                                 LocalDate date, LocalTime time, String homeAway) {
    }

    public record Result(String outcome, String hawksScore, String opponentScore, String note) {
    }

    public record Pick(UUID memberId, String role) {
    }

    // ---------- reading ----------

    public List<FixtureViews.Fixture> upcoming(CurrentMember me) {
        return repo.upcoming(club.clubId(), me.memberId()).stream().map(this::view).toList();
    }

    public List<FixtureViews.Fixture> past(CurrentMember me) {
        return repo.past(club.clubId(), me.memberId()).stream().map(this::view).toList();
    }

    public FixtureViews.FixtureDetail detail(CurrentMember me, UUID id) {
        FixtureRow row = find(me, id);
        boolean admin = me.role().atLeast(Role.ADMIN);
        List<FixtureViews.SquadMember> squad = repo.squad(club.clubId(), id).stream()
                .map(s -> new FixtureViews.SquadMember(s.memberId(), s.name(), s.status(),
                        admin || s.memberId().equals(me.memberId()) ? s.note() : null))
                .toList();
        List<FixtureViews.Selected> selection = row.selectionPublished() || admin
                ? repo.selection(id).stream().map(s -> new FixtureViews.Selected(s.memberId(), s.name(), s.role())).toList()
                : List.of();
        return new FixtureViews.FixtureDetail(view(row), squad, selection);
    }

    // ---------- members ----------

    public FixtureViews.FixtureDetail answer(CurrentMember me, UUID id, String status, String note) {
        FixtureRow row = find(me, id);
        if (!open(row)) {
            throw MatchesException.conflict(row.status().equals("cancelled")
                    ? "This match was cancelled."
                    : "This match has already started, so availability is closed.");
        }
        String answer = status == null ? "" : status.strip().toLowerCase();
        if (!ANSWERS.contains(answer)) {
            throw MatchesException.badRequest("Answer yes, maybe or no.");
        }
        repo.setAvailability(id, me.memberId(), answer, optional(note, "note", 200));
        return detail(me, id);
    }

    // ---------- admins ----------

    public FixtureViews.FixtureDetail create(CurrentMember actor, FixtureDetails request) {
        Details details = details(request);
        UUID id = tx.execute(s -> {
            UUID created = repo.insert(club.clubId(), details, actor.memberId());
            audit.record(club.clubId(), actor.memberId(), "fixture.created", "fixture", created,
                    map("opponent", details.opponent(), "competition", details.competition(),
                            "startsAt", details.startsAt()));
            return created;
        });
        return detail(actor, id);
    }

    public FixtureViews.FixtureDetail edit(CurrentMember actor, UUID id, FixtureDetails request) {
        find(actor, id);
        Details details = details(request);
        tx.executeWithoutResult(s -> {
            repo.update(id, details);
            audit.record(club.clubId(), actor.memberId(), "fixture.edited", "fixture", id,
                    map("opponent", details.opponent(), "startsAt", details.startsAt()));
        });
        return detail(actor, id);
    }

    /** Records (or corrects) the result and marks the fixture as played. */
    public FixtureViews.FixtureDetail recordResult(CurrentMember actor, UUID id, Result result) {
        FixtureRow row = find(actor, id);
        if (row.status().equals("cancelled")) {
            throw MatchesException.conflict("This match was cancelled, so it has no result.");
        }
        String outcome = result.outcome() == null ? "" : result.outcome().strip().toLowerCase();
        if (!OUTCOMES.contains(outcome)) {
            throw MatchesException.badRequest("Outcome must be won, lost, tied or no_result.");
        }
        String hawks = optional(result.hawksScore(), "Hawks score", 40);
        String opponent = optional(result.opponentScore(), "opponent's score", 40);
        String note = optional(result.note(), "note", 300);
        tx.executeWithoutResult(s -> {
            repo.setResult(id, outcome, hawks, opponent, note);
            audit.record(club.clubId(), actor.memberId(), "fixture.result_recorded", "fixture", id,
                    map("outcome", outcome, "hawksScore", hawks, "opponentScore", opponent));
        });
        return detail(actor, id);
    }

    public FixtureViews.FixtureDetail cancel(CurrentMember actor, UUID id, String reason) {
        FixtureRow row = find(actor, id);
        if (row.status().equals("completed")) {
            throw MatchesException.conflict("This match has a result. A played match can't be cancelled.");
        }
        String why = required(reason, "reason", 200);
        tx.executeWithoutResult(s -> {
            repo.cancel(id, why);
            audit.record(club.clubId(), actor.memberId(), "fixture.cancelled", "fixture", id, map("reason", why));
        });
        if (!row.status().equals("cancelled")) {
            push.notify(Topic.FIXTURE_CHANGES, null, "Match cancelled: vs " + row.opponent(),
                    when(row) + ". " + why, "/matches/" + id);
        }
        return detail(actor, id);
    }

    /**
     * Replaces the selected team. Members only see it once {@code publish} is true; saving with
     * {@code publish} false keeps (or returns it to) a draft.
     */
    public FixtureViews.FixtureDetail select(CurrentMember actor, UUID id, List<Pick> picks, boolean publish) {
        FixtureRow row = find(actor, id);
        if (row.status().equals("cancelled")) {
            throw MatchesException.conflict("This match was cancelled.");
        }
        List<Pick> team = picks == null ? List.of() : picks;
        if (team.size() > MAX_SELECTED) {
            throw MatchesException.badRequest("Pick at most " + MAX_SELECTED + " players.");
        }
        if (publish && team.isEmpty()) {
            throw MatchesException.badRequest("Pick the team before announcing it.");
        }
        Set<UUID> seen = new HashSet<>();
        int captains = 0;
        int keepers = 0;
        for (Pick p : team) {
            String role = p.role() == null || p.role().isBlank() ? "player" : p.role().strip().toLowerCase();
            if (p.memberId() == null || !ROLES.contains(role)) {
                throw MatchesException.badRequest("Each pick needs a member and a role: player, captain, wicketkeeper or twelfth.");
            }
            if (!seen.add(p.memberId())) {
                throw MatchesException.badRequest("The same member is picked twice.");
            }
            if (!repo.selectable(club.clubId(), p.memberId())) {
                throw MatchesException.badRequest("One of the picked members isn't in the club or is deactivated.");
            }
            captains += role.equals("captain") ? 1 : 0;
            keepers += role.equals("wicketkeeper") ? 1 : 0;
        }
        if (captains > 1 || keepers > 1) {
            throw MatchesException.badRequest("Pick at most one captain and one wicketkeeper.");
        }
        Set<UUID> alreadyTold = new HashSet<>();
        if (row.selectionPublished()) {
            repo.selection(id).forEach(r -> alreadyTold.add(r.memberId()));
        }
        tx.executeWithoutResult(s -> {
            repo.clearSelection(id);
            for (Pick p : team) {
                String role = p.role() == null || p.role().isBlank() ? "player" : p.role().strip().toLowerCase();
                repo.insertSelection(id, p.memberId(), role);
            }
            repo.setSelectionPublished(id, publish);
            audit.record(club.clubId(), actor.memberId(), publish ? "fixture.team_announced" : "fixture.team_saved",
                    "fixture", id, map("players", team.size()));
        });
        if (publish) {
            // Only people newly in the team: re-announcing after a change doesn't ping everyone again.
            List<UUID> newlyPicked = team.stream().map(Pick::memberId).filter(m -> !alreadyTold.contains(m)).toList();
            push.notify(Topic.TEAM, newlyPicked, "You're in the team vs " + row.opponent(),
                    when(row) + (row.venue() == null ? "" : " at " + row.venue()) + ". Open the app for the full team.",
                    "/matches/" + id);
        }
        return detail(actor, id);
    }

    // ---------- helpers ----------

    private FixtureRow find(CurrentMember me, UUID id) {
        return repo.find(club.clubId(), id, me.memberId()).orElseThrow(() -> MatchesException.notFound("fixture"));
    }

    private boolean open(FixtureRow row) {
        return row.status().equals("scheduled") && row.startsAt().isAfter(clock.instant());
    }

    /** e.g. "Sat 6 Dec, 09:30" in the club's time zone. */
    private String when(FixtureRow r) {
        return r.startsAt().atZone(zone).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH));
    }

    private FixtureViews.Fixture view(FixtureRow r) {
        ZonedDateTime local = r.startsAt().atZone(zone);
        FixtureViews.Answer mine = r.myStatus() == null ? null : new FixtureViews.Answer(r.myStatus(), r.myNote());
        int answered = r.yes() + r.maybe() + r.no();
        return new FixtureViews.Fixture(r.id(), r.competition(), r.opponent(), r.venue(), r.venueNotes(), r.mapUrl(),
                r.startsAt(), local.toLocalDate().toString(), local.toLocalTime().format(TIME), r.homeAway(), r.status(),
                open(r), r.outcome(), r.hawksScore(), r.opponentScore(), r.resultNote(), r.cancelReason(), mine,
                new FixtureViews.Counts(r.yes(), r.maybe(), r.no(), Math.max(0, r.activeMembers() - answered)),
                r.selectionPublished(), r.selectionPublished() ? r.mySelection() : null);
    }

    private Details details(FixtureDetails d) {
        if (d.date() == null || d.time() == null) {
            throw MatchesException.badRequest("Enter the date (YYYY-MM-DD) and start time (HH:MM).");
        }
        String homeAway = d.homeAway() == null || d.homeAway().isBlank() ? null : d.homeAway().strip().toLowerCase();
        if (homeAway != null && !HOME_AWAY.contains(homeAway)) {
            throw MatchesException.badRequest("homeAway must be home, away or neutral.");
        }
        String map = optional(d.mapUrl(), "map link", 500);
        if (map != null && !map.startsWith("https://")) {
            throw MatchesException.badRequest("The map link must start with https://");
        }
        Instant starts = ZonedDateTime.of(d.date(), d.time(), zone).toInstant();
        return new Details(required(d.competition(), "competition", 80), required(d.opponent(), "opponent", 80),
                optional(d.venue(), "venue", 120), optional(d.venueNotes(), "venue notes", 500), map, starts, homeAway);
    }

    private static String required(String value, String name, int max) {
        if (value == null || value.isBlank()) {
            throw MatchesException.badRequest("Enter the " + name + ".");
        }
        return optional(value, name, max);
    }

    private static String optional(String value, String name, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        if (v.length() > max) {
            throw MatchesException.badRequest("The " + name + " can be at most " + max + " characters.");
        }
        return v;
    }

    private static Map<String, String> map(Object... pairs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] != null) {
                out.put((String) pairs[i], String.valueOf(pairs[i + 1]));
            }
        }
        return out;
    }
}
