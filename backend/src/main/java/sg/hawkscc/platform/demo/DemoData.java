package sg.hawkscc.platform.demo;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import sg.hawkscc.platform.club.ClubContext;

/**
 * Sample notices and fixtures so a demo server isn't empty (HAWKS_DEMO_DATA=true). Runs only
 * when the club has no notices and no fixtures yet, so it never mixes into real data, and it
 * adds nothing to the finance ledger. Everything it adds is marked as an example.
 */
@Component
@ConditionalOnProperty(name = "hawks.demo-data", havingValue = "true")
@Order(10)
class DemoData implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoData.class);

    private final JdbcClient jdbc;
    private final ClubContext club;
    private final ZoneId zone;

    DemoData(JdbcClient jdbc, ClubContext club, @Value("${hawks.timezone:Asia/Singapore}") String zone) {
        this.jdbc = jdbc;
        this.club = club;
        this.zone = ZoneId.of(zone);
    }

    @Override
    public void run(ApplicationArguments args) {
        UUID clubId = club.clubId();
        boolean empty = jdbc.sql("""
                        select not exists (select 1 from announcements where club_id = :club)
                           and not exists (select 1 from fixtures where club_id = :club)""")
                .param("club", clubId).query(Boolean.class).single();
        UUID author = jdbc.sql("""
                        select id from members where club_id = :club and role = 'superuser' and status = 'active'
                        order by created_at limit 1""")
                .param("club", clubId).query(UUID.class).optional().orElse(null);
        if (!empty || author == null) {
            log.info("Demo data skipped: {}", author == null ? "no active superuser yet" : "the club already has notices or fixtures");
            return;
        }
        notice(clubId, author, "Welcome to the Hawks CC app (example)",
                "This is a sample notice to show how club news works. Members can react and reply. "
                        + "Admins can pin, edit or withdraw notices, and choose to email them too.", true);
        notice(clubId, author, "Nets this Saturday (example)",
                "Nets at 4pm. Bring your own water. Reply here if you're coming.", false);
        LocalDate today = LocalDate.now(zone);
        LocalDate saturday = today.plusDays((6 - today.getDayOfWeek().getValue() + 7) % 7 + 7);
        fixture(clubId, author, "SCA Club League (example)", "Example Rovers CC", at(saturday, 9, 30), "home");
        fixture(clubId, author, "BPL (example)", "Example Strikers", at(saturday.plusDays(7), 13, 0), "away");
        log.info("Added demo notices and fixtures");
    }

    private Instant at(LocalDate date, int hour, int minute) {
        return ZonedDateTime.of(date, LocalTime.of(hour, minute), zone).toInstant();
    }

    private void notice(UUID clubId, UUID author, String title, String body, boolean pinned) {
        jdbc.sql("""
                        insert into announcements (club_id, author_id, title, body, pinned, request_key)
                        values (:club, :author, :title, :body, :pinned, :key)""")
                .param("club", clubId).param("author", author).param("title", title).param("body", body)
                .param("pinned", pinned).param("key", "demo-" + UUID.randomUUID()).update();
    }

    private void fixture(UUID clubId, UUID author, String competition, String opponent, Instant startsAt, String homeAway) {
        jdbc.sql("""
                        insert into fixtures (club_id, competition, opponent, venue, venue_notes, starts_at, home_away,
                                              source, created_by)
                        values (:club, :competition, :opponent, 'Example Cricket Ground',
                                'Report 45 minutes before the start.', :starts, :homeAway, 'demo', :by)""")
                .param("club", clubId).param("competition", competition).param("opponent", opponent)
                .param("starts", java.sql.Timestamp.from(startsAt)).param("homeAway", homeAway).param("by", author)
                .update();
    }
}
