package sg.hawkscc.platform.matches;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL for fixtures, availability and selection (V7__fixtures.sql). Reads names and statuses
 * from the members table (owned by identity); never writes to it.
 */
@Repository
class FixtureRepository {

    private final JdbcClient jdbc;

    FixtureRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record FixtureRow(UUID id, String competition, String opponent, String venue, String venueNotes, String mapUrl,
                      Instant startsAt, String homeAway, String status, String outcome, String hawksScore,
                      String opponentScore, String resultNote, String cancelReason, boolean selectionPublished,
                      String myStatus, String myNote, String mySelection, int yes, int maybe, int no, int activeMembers) {
    }

    record Details(String competition, String opponent, String venue, String venueNotes, String mapUrl,
                   Instant startsAt, String homeAway) {
    }

    record SquadRow(UUID memberId, String name, String status, String note) {
    }

    record SelectedRow(UUID memberId, String name, String role) {
    }

    private static final String SELECT = """
            select f.id, f.competition, f.opponent, f.venue, f.venue_notes, f.map_url, f.starts_at, f.home_away,
                   f.status, f.outcome, f.hawks_score, f.opponent_score, f.result_note, f.cancel_reason,
                   f.selection_published_at is not null as published,
                   mine.status as my_status, mine.note as my_note,
                   (select s.role from selections s where s.fixture_id = f.id and s.member_id = :me) as my_selection,
                   (select count(*) from availability a join members m on m.id = a.member_id
                     where a.fixture_id = f.id and m.status = 'active' and a.status = 'yes') as n_yes,
                   (select count(*) from availability a join members m on m.id = a.member_id
                     where a.fixture_id = f.id and m.status = 'active' and a.status = 'maybe') as n_maybe,
                   (select count(*) from availability a join members m on m.id = a.member_id
                     where a.fixture_id = f.id and m.status = 'active' and a.status = 'no') as n_no,
                   (select count(*) from members m where m.club_id = f.club_id and m.status = 'active') as active_members
            from fixtures f
            left join availability mine on mine.fixture_id = f.id and mine.member_id = :me
            where f.club_id = :club""";

    /** Still to come, or started within the last 12 hours, so match day stays on the list. */
    private static final String UPCOMING = " and f.status = 'scheduled' and f.starts_at > now() - interval '12 hours'";

    private static FixtureRow row(ResultSet rs, int n) throws SQLException {
        return new FixtureRow(rs.getObject("id", UUID.class), rs.getString("competition"), rs.getString("opponent"),
                rs.getString("venue"), rs.getString("venue_notes"), rs.getString("map_url"),
                rs.getTimestamp("starts_at").toInstant(), rs.getString("home_away"), rs.getString("status"),
                rs.getString("outcome"), rs.getString("hawks_score"), rs.getString("opponent_score"),
                rs.getString("result_note"), rs.getString("cancel_reason"), rs.getBoolean("published"),
                rs.getString("my_status"), rs.getString("my_note"), rs.getString("my_selection"), rs.getInt("n_yes"),
                rs.getInt("n_maybe"), rs.getInt("n_no"), rs.getInt("active_members"));
    }

    List<FixtureRow> upcoming(UUID clubId, UUID me) {
        return jdbc.sql(SELECT + UPCOMING + " order by f.starts_at, f.id limit 100")
                .param("club", clubId).param("me", me).query(FixtureRepository::row).list();
    }

    /** Played, cancelled, or scheduled but long past. Newest first. */
    List<FixtureRow> past(UUID clubId, UUID me) {
        return jdbc.sql(SELECT + " and not (f.status = 'scheduled' and f.starts_at > now() - interval '12 hours')"
                        + " order by f.starts_at desc, f.id limit 100")
                .param("club", clubId).param("me", me).query(FixtureRepository::row).list();
    }

    Optional<FixtureRow> find(UUID clubId, UUID id, UUID me) {
        return jdbc.sql(SELECT + " and f.id = :id")
                .param("club", clubId).param("me", me).param("id", id).query(FixtureRepository::row).optional();
    }

    UUID insert(UUID clubId, Details d, UUID by) {
        return jdbc.sql("""
                        insert into fixtures (club_id, competition, opponent, venue, venue_notes, map_url, starts_at,
                                              home_away, created_by)
                        values (:club, :competition, :opponent, :venue, :notes, :map, :starts, :homeAway, :by)
                        returning id""")
                .param("club", clubId).param("competition", d.competition()).param("opponent", d.opponent())
                .param("venue", d.venue()).param("notes", d.venueNotes()).param("map", d.mapUrl())
                .param("starts", Timestamp.from(d.startsAt())).param("homeAway", d.homeAway()).param("by", by)
                .query(UUID.class).single();
    }

    void update(UUID id, Details d) {
        jdbc.sql("""
                        update fixtures set competition = :competition, opponent = :opponent, venue = :venue,
                               venue_notes = :notes, map_url = :map, starts_at = :starts, home_away = :homeAway,
                               updated_at = now()
                        where id = :id""")
                .param("id", id).param("competition", d.competition()).param("opponent", d.opponent())
                .param("venue", d.venue()).param("notes", d.venueNotes()).param("map", d.mapUrl())
                .param("starts", Timestamp.from(d.startsAt())).param("homeAway", d.homeAway())
                .update();
    }

    void setResult(UUID id, String outcome, String hawksScore, String opponentScore, String note) {
        jdbc.sql("""
                        update fixtures set status = 'completed', outcome = :outcome, hawks_score = :hawks,
                               opponent_score = :opponent, result_note = :note, updated_at = now()
                        where id = :id""")
                .param("id", id).param("outcome", outcome).param("hawks", hawksScore).param("opponent", opponentScore)
                .param("note", note).update();
    }

    void cancel(UUID id, String reason) {
        jdbc.sql("update fixtures set status = 'cancelled', cancel_reason = :reason, updated_at = now() where id = :id")
                .param("id", id).param("reason", reason).update();
    }

    void setAvailability(UUID fixtureId, UUID memberId, String status, String note) {
        jdbc.sql("""
                        insert into availability (fixture_id, member_id, status, note) values (:fixture, :member, :status, :note)
                        on conflict (fixture_id, member_id)
                        do update set status = excluded.status, note = excluded.note, updated_at = now()""")
                .param("fixture", fixtureId).param("member", memberId).param("status", status).param("note", note)
                .update();
    }

    /** Active members with their answer; those who said yes first, then maybe, no, and no answer. */
    List<SquadRow> squad(UUID clubId, UUID fixtureId) {
        return jdbc.sql("""
                        select m.id, m.display_name, a.status, a.note
                        from members m left join availability a on a.member_id = m.id and a.fixture_id = :fixture
                        where m.club_id = :club and m.status = 'active'
                        order by case a.status when 'yes' then 0 when 'maybe' then 1 when 'no' then 2 else 3 end,
                                 lower(m.display_name), m.id""")
                .param("club", clubId).param("fixture", fixtureId)
                .query((rs, n) -> new SquadRow(rs.getObject("id", UUID.class), rs.getString("display_name"),
                        rs.getString("status"), rs.getString("note")))
                .list();
    }

    List<SelectedRow> selection(UUID fixtureId) {
        return jdbc.sql("""
                        select s.member_id, m.display_name, s.role
                        from selections s join members m on m.id = s.member_id
                        where s.fixture_id = :fixture
                        order by case s.role when 'captain' then 0 when 'wicketkeeper' then 1 when 'player' then 2 else 3 end,
                                 lower(m.display_name), m.id""")
                .param("fixture", fixtureId)
                .query((rs, n) -> new SelectedRow(rs.getObject("member_id", UUID.class), rs.getString("display_name"),
                        rs.getString("role")))
                .list();
    }

    /** True if the member belongs to the club and isn't deactivated. */
    boolean selectable(UUID clubId, UUID memberId) {
        return jdbc.sql("select exists (select 1 from members where club_id = :club and id = :id and status <> 'deactivated')")
                .param("club", clubId).param("id", memberId).query(Boolean.class).single();
    }

    void clearSelection(UUID fixtureId) {
        jdbc.sql("delete from selections where fixture_id = :fixture").param("fixture", fixtureId).update();
    }

    void insertSelection(UUID fixtureId, UUID memberId, String role) {
        jdbc.sql("insert into selections (fixture_id, member_id, role) values (:fixture, :member, :role)")
                .param("fixture", fixtureId).param("member", memberId).param("role", role).update();
    }

    void setSelectionPublished(UUID fixtureId, boolean published) {
        jdbc.sql("""
                        update fixtures set selection_published_at = case when cast(:published as boolean) then now() else null end,
                               updated_at = now()
                        where id = :fixture""")
                .param("fixture", fixtureId).param("published", published).update();
    }
}
