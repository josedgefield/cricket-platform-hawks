package sg.hawkscc.platform.membership;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for V15__memberships.sql. Reads members (owned by identity) for names; never writes them. */
@Repository
class MembershipRepository {

    private final JdbcClient jdbc;

    MembershipRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record SeasonRow(UUID id, String label, LocalDate startsOn, LocalDate endsOn, int members) {
    }

    record Row(UUID memberId, String displayName, String memberStatus, String type, String status, String note) {
    }

    record Mine(String season, LocalDate startsOn, LocalDate endsOn, String type, String status) {
    }

    List<SeasonRow> seasons(UUID clubId) {
        return jdbc.sql("""
                        select s.id, s.label, s.starts_on, s.ends_on,
                               (select count(*) from memberships m where m.season_id = s.id) as n
                        from club_seasons s where s.club_id = :club order by s.starts_on desc""")
                .param("club", clubId)
                .query((rs, n) -> new SeasonRow(rs.getObject("id", UUID.class), rs.getString("label"),
                        rs.getDate("starts_on").toLocalDate(), rs.getDate("ends_on").toLocalDate(), rs.getInt("n")))
                .list();
    }

    Optional<SeasonRow> season(UUID clubId, UUID id) {
        return seasons(clubId).stream().filter(s -> s.id().equals(id)).findFirst();
    }

    boolean overlaps(UUID clubId, LocalDate starts, LocalDate ends) {
        return jdbc.sql("select exists (select 1 from club_seasons where club_id = :club and starts_on < :ends and ends_on > :starts)")
                .param("club", clubId).param("starts", Date.valueOf(starts)).param("ends", Date.valueOf(ends))
                .query(Boolean.class).single();
    }

    UUID insertSeason(UUID clubId, String label, LocalDate starts, LocalDate ends) {
        return jdbc.sql("insert into club_seasons (club_id, label, starts_on, ends_on) values (:club, :label, :starts, :ends) returning id")
                .param("club", clubId).param("label", label).param("starts", Date.valueOf(starts))
                .param("ends", Date.valueOf(ends)).query(UUID.class).single();
    }

    /** Every member who isn't erased, with their membership in this season if they have one. */
    List<Row> roster(UUID clubId, UUID seasonId) {
        return jdbc.sql("""
                        select m.id, m.display_name, m.status as member_status, ms.type, ms.status, ms.note
                        from members m
                        left join memberships ms on ms.member_id = m.id and ms.season_id = :season
                        where m.club_id = :club and m.email not like '%@erased.invalid'
                        order by ms.status is null, lower(m.display_name), m.id""")
                .param("club", clubId).param("season", seasonId)
                .query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("display_name"),
                        rs.getString("member_status"), rs.getString("type"), rs.getString("status"), rs.getString("note")))
                .list();
    }

    boolean memberInClub(UUID clubId, UUID memberId) {
        return jdbc.sql("select exists (select 1 from members where club_id = :club and id = :id)")
                .param("club", clubId).param("id", memberId).query(Boolean.class).single();
    }

    void upsert(UUID clubId, UUID seasonId, UUID memberId, String type, String status, String note, UUID by) {
        jdbc.sql("""
                        insert into memberships (season_id, member_id, club_id, type, status, note, updated_by)
                        values (:season, :member, :club, :type, :status, :note, :by)
                        on conflict (season_id, member_id) do update set type = excluded.type, status = excluded.status,
                            note = excluded.note, updated_by = excluded.updated_by, updated_at = now()""")
                .param("season", seasonId).param("member", memberId).param("club", clubId).param("type", type)
                .param("status", status).param("note", note).param("by", by).update();
    }

    int remove(UUID seasonId, UUID memberId) {
        return jdbc.sql("delete from memberships where season_id = :season and member_id = :member")
                .param("season", seasonId).param("member", memberId).update();
    }

    List<Mine> mine(UUID memberId) {
        return jdbc.sql("""
                        select s.label, s.starts_on, s.ends_on, m.type, m.status
                        from memberships m join club_seasons s on s.id = m.season_id
                        where m.member_id = :member order by s.starts_on desc""")
                .param("member", memberId)
                .query((rs, n) -> new Mine(rs.getString("label"), rs.getDate("starts_on").toLocalDate(),
                        rs.getDate("ends_on").toLocalDate(), rs.getString("type"), rs.getString("status")))
                .list();
    }
}
