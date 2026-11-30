package sg.hawkscc.platform.finance;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for V14__payment_reminders.sql. Reads members' emails (owned by identity) to send the reminder. */
@Repository
class ReminderRepository {

    private final JdbcClient jdbc;

    ReminderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Recipient(UUID id, String email, String displayName) {
    }

    record ReminderRow(UUID id, UUID memberId, String memberName, long owedCents, long overdueCents, String emailStatus,
                       Instant createdAt) {
    }

    Optional<Recipient> activeMember(UUID clubId, UUID memberId) {
        return jdbc.sql("select id, email, display_name from members where club_id = :club and id = :id and status = 'active'")
                .param("club", clubId).param("id", memberId)
                .query((rs, n) -> new Recipient(rs.getObject("id", UUID.class), rs.getString("email"),
                        rs.getString("display_name")))
                .optional();
    }

    Optional<Instant> lastReminder(UUID memberId) {
        return jdbc.sql("select max(created_at) from payment_reminders where member_id = :member")
                .param("member", memberId).query(Timestamp.class).optional().map(Timestamp::toInstant);
    }

    UUID insert(UUID clubId, UUID memberId, long owed, long overdue, UUID by) {
        return jdbc.sql("""
                        insert into payment_reminders (club_id, member_id, owed_cents, overdue_cents, sent_by)
                        values (:club, :member, :owed, :overdue, :by) returning id""")
                .param("club", clubId).param("member", memberId).param("owed", owed).param("overdue", overdue)
                .param("by", by).query(UUID.class).single();
    }

    void emailResult(UUID id, boolean sent) {
        jdbc.sql("update payment_reminders set email_status = :status where id = :id")
                .param("id", id).param("status", sent ? "sent" : "failed").update();
    }

    List<ReminderRow> recent(UUID clubId, int limit) {
        return jdbc.sql("""
                        select r.id, r.member_id, m.display_name, r.owed_cents, r.overdue_cents, r.email_status, r.created_at
                        from payment_reminders r join members m on m.id = r.member_id
                        where r.club_id = :club order by r.created_at desc limit :limit""")
                .param("club", clubId).param("limit", limit)
                .query((rs, n) -> new ReminderRow(rs.getObject("id", UUID.class), rs.getObject("member_id", UUID.class),
                        rs.getString("display_name"), rs.getLong("owed_cents"), rs.getLong("overdue_cents"),
                        rs.getString("email_status"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }
}
