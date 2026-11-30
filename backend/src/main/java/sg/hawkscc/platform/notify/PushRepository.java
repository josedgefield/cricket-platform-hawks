package sg.hawkscc.platform.notify;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for V11__push_notifications.sql. Reads members (owned by identity) to skip deactivated people. */
@Repository
class PushRepository {

    private final JdbcClient jdbc;

    PushRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A phone that signs in as someone else moves to them. */
    void saveDevice(UUID clubId, UUID memberId, String token, String platform) {
        jdbc.sql("""
                        insert into push_devices (club_id, member_id, token, platform)
                        values (:club, :member, :token, :platform)
                        on conflict (token) do update set club_id = excluded.club_id, member_id = excluded.member_id,
                            platform = excluded.platform, last_seen_at = now(), disabled_at = null, disabled_reason = null""")
                .param("club", clubId).param("member", memberId).param("token", token).param("platform", platform)
                .update();
    }

    int disableDevice(UUID memberId, String token, String reason) {
        return jdbc.sql("""
                        update push_devices set disabled_at = now(), disabled_reason = :reason
                        where token = :token and member_id = :member and disabled_at is null""")
                .param("member", memberId).param("token", token).param("reason", reason).update();
    }

    void disableToken(String token, String reason) {
        jdbc.sql("update push_devices set disabled_at = now(), disabled_reason = :reason where token = :token and disabled_at is null")
                .param("token", token).param("reason", reason).update();
    }

    /** Personal data erased: forget their phones and settings entirely. */
    void forget(UUID memberId) {
        jdbc.sql("delete from push_devices where member_id = :member").param("member", memberId).update();
        jdbc.sql("delete from notification_settings where member_id = :member").param("member", memberId).update();
    }

    int activeDevices(UUID memberId) {
        return jdbc.sql("select count(*) from push_devices where member_id = :member and disabled_at is null")
                .param("member", memberId).query(Integer.class).single();
    }

    Map<String, Boolean> settings(UUID memberId) {
        Map<String, Boolean> out = new HashMap<>();
        jdbc.sql("select topic, enabled from notification_settings where member_id = :member").param("member", memberId)
                .query((rs, n) -> out.put(rs.getString("topic"), rs.getBoolean("enabled"))).list();
        return out;
    }

    void saveSetting(UUID memberId, String topic, boolean enabled) {
        jdbc.sql("""
                        insert into notification_settings (member_id, topic, enabled) values (:member, :topic, :enabled)
                        on conflict (member_id, topic) do update set enabled = excluded.enabled, updated_at = now()""")
                .param("member", memberId).param("topic", topic).param("enabled", enabled).update();
    }

    /** Live phones of active members who haven't turned the topic off; {@code members} null means everyone. */
    List<String> tokens(UUID clubId, String topic, Collection<UUID> members) {
        String filter = members == null ? "" : " and m.id in (:members)";
        var sql = jdbc.sql("""
                        select d.token from push_devices d
                        join members m on m.id = d.member_id and m.club_id = :club and m.status = 'active'
                        left join notification_settings s on s.member_id = m.id and s.topic = :topic
                        where d.club_id = :club and d.disabled_at is null and coalesce(s.enabled, true)""" + filter
                        + " order by d.created_at")
                .param("club", clubId).param("topic", topic);
        if (members != null) {
            sql = sql.param("members", members);
        }
        return sql.query(String.class).list();
    }

    UUID startSend(UUID clubId, String topic, String title, int devices) {
        return jdbc.sql("insert into push_sends (club_id, topic, title, devices) values (:club, :topic, :title, :devices) returning id")
                .param("club", clubId).param("topic", topic).param("title", title).param("devices", devices)
                .query(UUID.class).single();
    }

    void finishSend(UUID id, int sent, int failed, String error) {
        jdbc.sql("update push_sends set sent = :sent, failed = :failed, error = :error, finished_at = now() where id = :id")
                .param("id", id).param("sent", sent).param("failed", failed).param("error", error).update();
    }
}
