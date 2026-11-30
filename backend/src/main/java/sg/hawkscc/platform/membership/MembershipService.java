package sg.hawkscc.platform.membership;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.identity.CurrentMember;

/**
 * Club seasons and memberships (ID-4): who is a full, student, social or guest member this
 * season, and whether they're active, inactive, a guest or alumni. Admins manage them; members
 * see their own. Every change is audited.
 */
@Service
public class MembershipService {

    static final Set<String> TYPES = Set.of("full", "student", "social", "guest");
    static final Set<String> STATUSES = Set.of("active", "inactive", "guest", "alumni");

    public record Season(UUID id, String label, LocalDate startsOn, LocalDate endsOn, boolean current, int members) {
    }

    public record Entry(UUID memberId, String name, String memberStatus, String type, String status, String note) {
    }

    public record Roster(Season season, List<Entry> members) {
    }

    public record MyMembership(String season, LocalDate startsOn, LocalDate endsOn, boolean current, String type,
                               String status) {
    }

    private final MembershipRepository repo;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ZoneId zone;

    public MembershipService(MembershipRepository repo, AuditLog audit, ClubContext club, TransactionTemplate tx,
                             Clock clock, @Value("${hawks.timezone:Asia/Singapore}") String zone) {
        this.repo = repo;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    public List<Season> seasons() {
        LocalDate today = today();
        return repo.seasons(club.clubId()).stream().map(s -> season(s, today)).toList();
    }

    public Season createSeason(CurrentMember actor, String label, LocalDate startsOn, LocalDate endsOn) {
        String name = label == null ? "" : label.strip();
        if (name.isEmpty() || name.length() > 40) {
            throw bad("Give the season a name of up to 40 characters, e.g. 2026.");
        }
        if (startsOn == null || endsOn == null || !endsOn.isAfter(startsOn)) {
            throw bad("The season needs a start date and a later end date.");
        }
        UUID clubId = club.clubId();
        if (repo.overlaps(clubId, startsOn, endsOn)) {
            throw new MembershipException(HttpStatus.CONFLICT, "Those dates overlap another season.");
        }
        try {
            UUID id = tx.execute(s -> {
                UUID created = repo.insertSeason(clubId, name, startsOn, endsOn);
                audit.record(clubId, actor.memberId(), "season.created", "club_season", created, Map.of("label", name));
                return created;
            });
            return season(repo.season(clubId, id).orElseThrow(), today());
        } catch (DuplicateKeyException e) {
            throw new MembershipException(HttpStatus.CONFLICT, "There's already a season called " + name + ".");
        }
    }

    public Roster roster(UUID seasonId) {
        MembershipRepository.SeasonRow s = find(seasonId);
        List<Entry> entries = repo.roster(club.clubId(), seasonId).stream()
                .map(r -> new Entry(r.memberId(), r.displayName(), r.memberStatus(), r.type(), r.status(), r.note()))
                .toList();
        return new Roster(season(s, today()), entries);
    }

    public Roster set(CurrentMember actor, UUID seasonId, UUID memberId, String type, String status, String note) {
        find(seasonId);
        UUID clubId = club.clubId();
        if (!repo.memberInClub(clubId, memberId)) {
            throw new MembershipException(HttpStatus.NOT_FOUND, "No such member.");
        }
        String t = type == null ? "" : type.strip().toLowerCase();
        String st = status == null ? "" : status.strip().toLowerCase();
        if (!TYPES.contains(t)) {
            throw bad("Type must be full, student, social or guest.");
        }
        if (!STATUSES.contains(st)) {
            throw bad("Status must be active, inactive, guest or alumni.");
        }
        String n = note == null || note.isBlank() ? null : note.strip();
        if (n != null && n.length() > 200) {
            throw bad("Keep the note under 200 characters.");
        }
        tx.executeWithoutResult(s -> {
            repo.upsert(clubId, seasonId, memberId, t, st, n, actor.memberId());
            audit.record(clubId, actor.memberId(), "membership.set", "member", memberId,
                    Map.of("seasonId", seasonId.toString(), "type", t, "status", st));
        });
        return roster(seasonId);
    }

    public Roster remove(CurrentMember actor, UUID seasonId, UUID memberId) {
        find(seasonId);
        UUID clubId = club.clubId();
        tx.executeWithoutResult(s -> {
            if (repo.remove(seasonId, memberId) > 0) {
                audit.record(clubId, actor.memberId(), "membership.removed", "member", memberId,
                        Map.of("seasonId", seasonId.toString()));
            }
        });
        return roster(seasonId);
    }

    public List<MyMembership> mine(CurrentMember me) {
        LocalDate today = today();
        return repo.mine(me.memberId()).stream()
                .map(m -> new MyMembership(m.season(), m.startsOn(), m.endsOn(),
                        !today.isBefore(m.startsOn()) && !today.isAfter(m.endsOn()), m.type(), m.status()))
                .toList();
    }

    private MembershipRepository.SeasonRow find(UUID id) {
        return repo.season(club.clubId(), id)
                .orElseThrow(() -> new MembershipException(HttpStatus.NOT_FOUND, "No such season."));
    }

    private Season season(MembershipRepository.SeasonRow s, LocalDate today) {
        return new Season(s.id(), s.label(), s.startsOn(), s.endsOn(),
                !today.isBefore(s.startsOn()) && !today.isAfter(s.endsOn()), s.members());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    private static MembershipException bad(String message) {
        return new MembershipException(HttpStatus.BAD_REQUEST, message);
    }
}
