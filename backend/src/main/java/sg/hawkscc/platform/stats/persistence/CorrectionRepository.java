package sg.hawkscc.platform.stats.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for V13__stat_corrections.sql. Rows are only ever added or marked withdrawn. */
@Repository
public class CorrectionRepository {

    private final JdbcClient jdbc;

    public CorrectionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Key(UUID playerId, UUID competitionId) {
    }

    public record CorrectionRow(UUID id, UUID playerId, String playerName, UUID competitionId, String competitionName,
                                String field, int value, String reason, String createdBy, Instant createdAt,
                                Instant withdrawnAt, String withdrawnBy) {
    }

    /** Live corrections, per (player, competition): column → value. */
    public Map<Key, Map<String, Integer>> live(UUID clubId) {
        Map<Key, Map<String, Integer>> out = new HashMap<>();
        jdbc.sql("select player_id, competition_id, field, value from stat_corrections where club_id = :club and withdrawn_at is null")
                .param("club", clubId)
                .query((rs, n) -> out.computeIfAbsent(new Key(rs.getObject("player_id", UUID.class),
                                rs.getObject("competition_id", UUID.class)), k -> new HashMap<>())
                        .put(rs.getString("field"), rs.getInt("value")))
                .list();
        return out;
    }

    private static final String SELECT = """
            select c.*, p.display_name as player_name, k.name as competition_name
            from stat_corrections c join players p on p.id = c.player_id join competitions k on k.id = c.competition_id
            """;

    /** History, newest first; {@code playerId} null for every player. */
    public List<CorrectionRow> history(UUID clubId, UUID playerId) {
        return jdbc.sql(SELECT + " where c.club_id = :club and (cast(:player as uuid) is null or c.player_id = cast(:player as uuid))"
                        + " order by c.created_at desc")
                .param("club", clubId).param("player", playerId).query(CorrectionRepository::row).list();
    }

    public Optional<CorrectionRow> find(UUID clubId, UUID id) {
        return jdbc.sql(SELECT + " where c.club_id = :club and c.id = :id")
                .param("club", clubId).param("id", id).query(CorrectionRepository::row).optional();
    }

    /** True if the player has an imported line in this competition (there's something to correct). */
    public boolean hasLine(UUID clubId, UUID playerId, UUID competitionId) {
        return jdbc.sql("""
                        select exists (select 1 from player_competition_stats
                                       where club_id = :club and player_id = :player and competition_id = :comp)""")
                .param("club", clubId).param("player", playerId).param("comp", competitionId)
                .query(Boolean.class).single();
    }

    public void withdrawLive(UUID playerId, UUID competitionId, String field, String by) {
        jdbc.sql("""
                        update stat_corrections set withdrawn_at = now(), withdrawn_by = :by
                        where player_id = :player and competition_id = :comp and field = :field and withdrawn_at is null""")
                .param("player", playerId).param("comp", competitionId).param("field", field).param("by", by).update();
    }

    public boolean withdraw(UUID id, String by) {
        return jdbc.sql("update stat_corrections set withdrawn_at = now(), withdrawn_by = :by where id = :id and withdrawn_at is null")
                .param("id", id).param("by", by).update() == 1;
    }

    public UUID insert(UUID clubId, UUID playerId, UUID competitionId, String field, int value, String reason, String by) {
        return jdbc.sql("""
                        insert into stat_corrections (club_id, player_id, competition_id, field, value, reason, created_by)
                        values (:club, :player, :comp, :field, :value, :reason, :by) returning id""")
                .param("club", clubId).param("player", playerId).param("comp", competitionId).param("field", field)
                .param("value", value).param("reason", reason).param("by", by).query(UUID.class).single();
    }

    private static CorrectionRow row(ResultSet rs, int n) throws SQLException {
        return new CorrectionRow(rs.getObject("id", UUID.class), rs.getObject("player_id", UUID.class),
                rs.getString("player_name"), rs.getObject("competition_id", UUID.class), rs.getString("competition_name"),
                rs.getString("field"), rs.getInt("value"), rs.getString("reason"), rs.getString("created_by"),
                instant(rs, "created_at"), instant(rs, "withdrawn_at"), rs.getString("withdrawn_by"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
