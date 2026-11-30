package sg.hawkscc.platform.privacy;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL for V12__privacy_requests.sql, plus read-only queries that gather one member's own
 * records from other modules' tables for "download my data". It never writes outside its table.
 */
@Repository
class PrivacyRepository {

    private final JdbcClient jdbc;

    PrivacyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record RequestRow(UUID id, UUID memberId, String memberName, String reason, String status, String handledNote,
                      Instant createdAt, Instant handledAt) {
    }

    // ---------- requests ----------

    UUID insertRequest(UUID clubId, UUID memberId, String reason) {
        return jdbc.sql("insert into privacy_requests (club_id, member_id, reason) values (:club, :member, :reason) returning id")
                .param("club", clubId).param("member", memberId).param("reason", reason).query(UUID.class).single();
    }

    private static final String SELECT = """
            select r.id, r.member_id, m.display_name, r.reason, r.status, r.handled_note, r.created_at, r.handled_at
            from privacy_requests r join members m on m.id = r.member_id
            """;

    List<RequestRow> requests(UUID clubId, String status) {
        return jdbc.sql(SELECT + " where r.club_id = :club and (cast(:status as text) is null or r.status = cast(:status as text))"
                        + " order by r.created_at desc")
                .param("club", clubId).param("status", status).query(PrivacyRepository::request).list();
    }

    List<RequestRow> requestsOf(UUID memberId) {
        return jdbc.sql(SELECT + " where r.member_id = :member order by r.created_at desc")
                .param("member", memberId).query(PrivacyRepository::request).list();
    }

    Optional<RequestRow> find(UUID clubId, UUID id) {
        return jdbc.sql(SELECT + " where r.club_id = :club and r.id = :id")
                .param("club", clubId).param("id", id).query(PrivacyRepository::request).optional();
    }

    boolean close(UUID id, String status, UUID by, String note) {
        return jdbc.sql("""
                        update privacy_requests set status = :status, handled_by = :by, handled_note = :note, handled_at = now()
                        where id = :id and status = 'open'""")
                .param("id", id).param("status", status).param("by", by).param("note", note).update() == 1;
    }

    private static RequestRow request(ResultSet rs, int n) throws SQLException {
        return new RequestRow(rs.getObject("id", UUID.class), rs.getObject("member_id", UUID.class),
                rs.getString("display_name"), rs.getString("reason"), rs.getString("status"),
                rs.getString("handled_note"), instant(rs, "created_at"), instant(rs, "handled_at"));
    }

    // ---------- the member's own records, for the export ----------

    List<Map<String, Object>> availability(UUID memberId) {
        return rows("""
                select f.competition, f.opponent, f.starts_at, a.status, a.note, a.updated_at
                from availability a join fixtures f on f.id = a.fixture_id
                where a.member_id = :member order by f.starts_at""", memberId);
    }

    List<Map<String, Object>> selections(UUID memberId) {
        return rows("""
                select f.competition, f.opponent, f.starts_at, s.role
                from selections s join fixtures f on f.id = s.fixture_id
                where s.member_id = :member and f.selection_published_at is not null order by f.starts_at""", memberId);
    }

    List<Map<String, Object>> noticeReplies(UUID memberId) {
        return rows("""
                select a.title as notice, r.body, r.created_at, r.hidden_at
                from announcement_replies r join announcements a on a.id = r.announcement_id
                where r.member_id = :member order by r.created_at""", memberId);
    }

    List<Map<String, Object>> noticeReactions(UUID memberId) {
        return rows("""
                select a.title as notice, x.reaction, x.created_at
                from announcement_reactions x join announcements a on a.id = x.announcement_id
                where x.member_id = :member order by x.created_at""", memberId);
    }

    /** Anonymous feedback stores no member, so only feedback sent with a name is theirs to export. */
    List<Map<String, Object>> feedback(UUID memberId) {
        return rows("select category, body, status, created_at from feedback where member_id = :member order by created_at",
                memberId);
    }

    private List<Map<String, Object>> rows(String sql, UUID memberId) {
        return jdbc.sql(sql).param("member", memberId).query((rs, n) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            var meta = rs.getMetaData();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                Object v = rs.getObject(i);
                row.put(camel(meta.getColumnLabel(i)), v instanceof Timestamp t ? t.toInstant() : v);
            }
            return row;
        }).list();
    }

    static String camel(String column) {
        StringBuilder out = new StringBuilder();
        boolean up = false;
        for (char c : column.toCharArray()) {
            if (c == '_') {
                up = true;
            } else {
                out.append(up ? Character.toUpperCase(c) : c);
                up = false;
            }
        }
        return out.toString();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
