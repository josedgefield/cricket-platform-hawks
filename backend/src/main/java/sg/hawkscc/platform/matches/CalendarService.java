package sg.hawkscc.platform.matches;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.MemberErased;

/**
 * A personal calendar feed (iCalendar) of the club's fixtures, for Google Calendar, Apple
 * Calendar or Outlook to subscribe to (docs/07). The link holds a random token; only its hash
 * is stored. Making a new link turns the old one off.
 */
@Service
public class CalendarService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final long MATCH_HOURS = 4;

    private final JdbcClient jdbc;
    private final ClubContext club;
    private final AuditLog audit;
    private final TransactionTemplate tx;
    private final String baseUrl;

    public CalendarService(JdbcClient jdbc, ClubContext club, AuditLog audit, TransactionTemplate tx,
                           @Value("${hawks.app.base-url}") String baseUrl) {
        this.jdbc = jdbc;
        this.club = club;
        this.audit = audit;
        this.tx = tx;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /** @param url the link to add to a calendar app; shown only when it is made */
    public record Feed(boolean active, String url) {
    }

    public Feed status(CurrentMember me) {
        boolean active = jdbc.sql("select exists (select 1 from calendar_feeds where member_id = :m and revoked_at is null)")
                .param("m", me.memberId()).query(Boolean.class).single();
        return new Feed(active, null);
    }

    /** A new link; the previous one (if any) stops working. */
    public Feed create(CurrentMember me) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tx.executeWithoutResult(s -> {
            revoke(me.memberId());
            jdbc.sql("insert into calendar_feeds (member_id, token_hash) values (:m, :h)")
                    .param("m", me.memberId()).param("h", hash(token)).update();
            audit.record(club.clubId(), me.memberId(), "calendar.link_created", "member", me.memberId(), Map.of());
        });
        return new Feed(true, baseUrl + "/api/calendar/" + token + ".ics");
    }

    public void turnOff(CurrentMember me) {
        revoke(me.memberId());
    }

    /** Their calendar link stops working when their personal data is erased. */
    @EventListener
    void on(MemberErased erased) {
        revoke(erased.memberId());
    }

    private void revoke(UUID memberId) {
        jdbc.sql("update calendar_feeds set revoked_at = now() where member_id = :m and revoked_at is null")
                .param("m", memberId).update();
    }

    /** The calendar for a feed token, or empty if the link is unknown, turned off, or its member deactivated. */
    public Optional<String> calendar(String token) {
        if (token == null || token.length() > 100) {
            return Optional.empty();
        }
        Optional<UUID> member = jdbc.sql("""
                        select f.member_id from calendar_feeds f join members m on m.id = f.member_id
                        where f.token_hash = :h and f.revoked_at is null and m.status = 'active' and m.club_id = :club""")
                .param("h", hash(token)).param("club", club.clubId()).query(UUID.class).optional();
        return member.map(this::render);
    }

    private record Event(UUID id, String competition, String opponent, String venue, String notes, String mapUrl,
                         Instant startsAt, String status, String outcome, String hawksScore, String opponentScore,
                         String myAnswer, String mySelection, Instant updatedAt) {
    }

    private String render(UUID memberId) {
        List<Event> events = jdbc.sql("""
                        select f.id, f.competition, f.opponent, f.venue, f.venue_notes, f.map_url, f.starts_at, f.status,
                               f.outcome, f.hawks_score, f.opponent_score, a.status as my_answer,
                               case when f.selection_published_at is not null then s.role end as my_selection, f.updated_at
                        from fixtures f
                        left join availability a on a.fixture_id = f.id and a.member_id = :m
                        left join selections s on s.fixture_id = f.id and s.member_id = :m
                        where f.club_id = :club and f.starts_at > now() - interval '60 days'
                        order by f.starts_at""")
                .param("m", memberId).param("club", club.clubId())
                .query((rs, n) -> new Event(rs.getObject("id", UUID.class), rs.getString("competition"),
                        rs.getString("opponent"), rs.getString("venue"), rs.getString("venue_notes"), rs.getString("map_url"),
                        rs.getTimestamp("starts_at").toInstant(), rs.getString("status"), rs.getString("outcome"),
                        rs.getString("hawks_score"), rs.getString("opponent_score"), rs.getString("my_answer"),
                        rs.getString("my_selection"), rs.getTimestamp("updated_at").toInstant()))
                .list();
        String clubName = club.current().name();
        StringBuilder ics = new StringBuilder();
        line(ics, "BEGIN:VCALENDAR");
        line(ics, "VERSION:2.0");
        line(ics, "PRODID:-//Hawks CC//Club app//EN");
        line(ics, "CALSCALE:GREGORIAN");
        line(ics, "METHOD:PUBLISH");
        line(ics, "X-WR-CALNAME:" + escape(clubName + " fixtures"));
        line(ics, "X-PUBLISHED-TTL:PT6H");
        for (Event e : events) {
            StringBuilder description = new StringBuilder(e.competition());
            if ("completed".equals(e.status()) && e.outcome() != null) {
                description.append("\nResult: ").append(e.outcome().replace('_', ' '));
                if (e.hawksScore() != null) {
                    description.append("\nHawks ").append(e.hawksScore());
                }
                if (e.opponentScore() != null) {
                    description.append("\n").append(e.opponent()).append(' ').append(e.opponentScore());
                }
            }
            if (e.mySelection() != null) {
                description.append("\nYou're in the team (").append(e.mySelection()).append(").");
            } else if (e.myAnswer() != null) {
                description.append("\nYour availability: ").append(e.myAnswer());
            } else if ("scheduled".equals(e.status())) {
                description.append("\nYou haven't said whether you can play yet.");
            }
            if (e.notes() != null) {
                description.append("\n").append(e.notes());
            }
            description.append("\n").append(baseUrl).append("/matches/").append(e.id());
            line(ics, "BEGIN:VEVENT");
            line(ics, "UID:" + e.id() + "@hawkscc");
            line(ics, "DTSTAMP:" + STAMP.format(e.updatedAt()));
            line(ics, "DTSTART:" + STAMP.format(e.startsAt()));
            line(ics, "DTEND:" + STAMP.format(e.startsAt().plusSeconds(MATCH_HOURS * 3600)));
            line(ics, "SUMMARY:" + escape(("cancelled".equals(e.status()) ? "CANCELLED: " : "") + "Hawks CC vs " + e.opponent()));
            if (e.venue() != null) {
                line(ics, "LOCATION:" + escape(e.venue()));
            }
            line(ics, "DESCRIPTION:" + escape(description.toString()));
            if (e.mapUrl() != null) {
                line(ics, "URL:" + e.mapUrl());
            }
            line(ics, "STATUS:" + ("cancelled".equals(e.status()) ? "CANCELLED" : "CONFIRMED"));
            line(ics, "END:VEVENT");
        }
        line(ics, "END:VCALENDAR");
        return ics.toString();
    }

    /** iCalendar text escaping (RFC 5545 §3.3.11). */
    static String escape(String text) {
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n");
    }

    /** Adds a line, folded at 75 bytes as RFC 5545 requires, without splitting a character. */
    static void line(StringBuilder out, String content) {
        int bytes = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < content.length(); ) {
            int cp = content.codePointAt(i);
            int size = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (bytes + size > 75) {
                out.append(current).append("\r\n ");
                current.setLength(0);
                bytes = 1;
            }
            current.appendCodePoint(cp);
            bytes += size;
            i += Character.charCount(cp);
        }
        out.append(current).append("\r\n");
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
