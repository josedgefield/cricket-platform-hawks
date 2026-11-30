package sg.hawkscc.platform.comms;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.identity.CurrentMember;

/**
 * Feedback to the committee (docs/07): any member sends it, optionally anonymously; admins
 * read it and mark it handled. Anonymous feedback stores no member id. To slow down flooding,
 * each member may send 5 an hour, counted in memory against a hash of their id.
 */
@Service
public class FeedbackService {

    private static final Set<String> CATEGORIES = Set.of("app", "club", "other");
    private static final Set<String> STATUSES = Set.of("new", "read", "done");
    private static final int PER_HOUR = 5;

    private final JdbcClient jdbc;
    private final ClubContext club;
    private final AuditLog audit;
    private final Clock clock;
    private final Map<String, List<Instant>> recent = new ConcurrentHashMap<>();

    public FeedbackService(JdbcClient jdbc, ClubContext club, AuditLog audit, Clock clock) {
        this.jdbc = jdbc;
        this.club = club;
        this.audit = audit;
        this.clock = clock;
    }

    /** @param from null when anonymous */
    public record Item(UUID id, String category, String body, String status, String from, Instant createdAt) {
    }

    public void send(CurrentMember me, String category, String body, boolean anonymous) {
        String cat = category == null ? "" : category.strip().toLowerCase();
        if (!CATEGORIES.contains(cat)) {
            throw CommsException.badRequest("Category must be app, club or other.");
        }
        if (body == null || body.isBlank()) {
            throw CommsException.badRequest("Write your feedback first.");
        }
        String text = body.strip();
        if (text.length() > 3000) {
            throw CommsException.badRequest("Feedback can be at most 3000 characters.");
        }
        throttle(me.memberId());
        jdbc.sql("insert into feedback (club_id, member_id, category, body) values (:club, :member, :category, :body)")
                .param("club", club.clubId()).param("member", anonymous ? null : me.memberId())
                .param("category", cat).param("body", text).update();
    }

    public List<Item> list(String status) {
        String s = status == null || status.isBlank() ? null : status.strip().toLowerCase();
        if (s != null && !STATUSES.contains(s)) {
            throw CommsException.badRequest("Status must be new, read or done.");
        }
        return jdbc.sql("""
                        select f.id, f.category, f.body, f.status, m.display_name, f.created_at
                        from feedback f left join members m on m.id = f.member_id
                        where f.club_id = :club and (cast(:status as text) is null or f.status = cast(:status as text))
                        order by f.created_at desc limit 200""")
                .param("club", club.clubId()).param("status", s)
                .query((rs, n) -> new Item(rs.getObject("id", UUID.class), rs.getString("category"), rs.getString("body"),
                        rs.getString("status"), rs.getString("display_name"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    public void setStatus(CurrentMember actor, UUID id, String status) {
        String s = status == null ? "" : status.strip().toLowerCase();
        if (!STATUSES.contains(s)) {
            throw CommsException.badRequest("Status must be new, read or done.");
        }
        int updated = jdbc.sql("update feedback set status = :status, updated_at = :now where club_id = :club and id = :id")
                .param("status", s).param("now", Timestamp.from(clock.instant())).param("club", club.clubId()).param("id", id)
                .update();
        if (updated == 0) {
            throw CommsException.notFound("feedback");
        }
        audit.record(club.clubId(), actor.memberId(), "feedback.status_changed", "feedback", id, Map.of("status", s));
    }

    private void throttle(UUID memberId) {
        String key = Integer.toHexString(memberId.hashCode());
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofHours(1));
        if (recent.size() > 10_000) {
            recent.clear();
        }
        List<Instant> times = recent.compute(key, (k, old) -> {
            List<Instant> kept = old == null ? List.of() : old.stream().filter(t -> t.isAfter(cutoff)).toList();
            return kept;
        });
        if (times.size() >= PER_HOUR) {
            throw new CommsException(HttpStatus.TOO_MANY_REQUESTS, "Thanks for all the feedback! Please wait a while before sending more.");
        }
        recent.compute(key, (k, old) -> {
            var list = new java.util.ArrayList<>(old == null ? List.<Instant>of() : old);
            list.add(now);
            return List.copyOf(list);
        });
    }
}
