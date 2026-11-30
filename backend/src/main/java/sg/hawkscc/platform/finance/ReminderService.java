package sg.hawkscc.platform.finance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.finance.domain.Ledger;
import sg.hawkscc.platform.finance.domain.LedgerRows;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.MailGateway;
import sg.hawkscc.platform.notify.PushService;
import sg.hawkscc.platform.notify.Topic;

/**
 * Payment reminders (FI-10). An admin reminds everyone who owes, or chosen members. Each member
 * gets at most one reminder a week, by email (with what's due) and a push notification (which
 * never shows amounts: phones show it on the lock screen). Sending runs in the background; each
 * reminder and how its email went is stored, and audited.
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    static final Duration MIN_GAP = Duration.ofDays(7);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    public record Result(int reminded, int remindedRecently, int nothingOwed, int notActive) {
    }

    public record Reminder(UUID id, UUID memberId, String memberName, long owedCents, long overdueCents,
                           String emailStatus, Instant createdAt) {
    }

    private record Planned(UUID reminderId, ReminderRepository.Recipient to, Ledger ledger) {
    }

    private final ReminderRepository reminders;
    private final FinanceRepository ledgers;
    private final PushService push;
    private final MailGateway mail;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ZoneId zone;
    private final String baseUrl;
    private final Executor background;

    public ReminderService(ReminderRepository reminders, FinanceRepository ledgers, PushService push, MailGateway mail,
                           AuditLog audit, ClubContext club, TransactionTemplate tx, Clock clock,
                           @Value("${hawks.timezone:Asia/Singapore}") String zone,
                           @Value("${hawks.app.base-url}") String baseUrl,
                           @Value("${hawks.comms.email-in-background:true}") boolean inBackground) {
        this.reminders = reminders;
        this.ledgers = ledgers;
        this.push = push;
        this.mail = mail;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.background = inBackground ? task -> Thread.ofVirtual().name("payment-reminders").start(task) : Runnable::run;
    }

    /** @param memberIds who to remind; null or empty means every active member who owes */
    public Result remind(CurrentMember actor, List<UUID> memberIds) {
        UUID clubId = club.clubId();
        Map<UUID, LedgerRows> all = ledgers.ledgers(clubId);
        List<UUID> targets = memberIds == null || memberIds.isEmpty()
                ? ledgers.members(clubId).stream().filter(m -> m.status().equals("active")).map(FinanceRepository.MemberRef::id).toList()
                : memberIds.stream().distinct().toList();
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Instant now = clock.instant();
        int recently = 0;
        int nothing = 0;
        int inactive = 0;
        List<Planned> planned = new ArrayList<>();
        for (UUID id : targets) {
            Optional<ReminderRepository.Recipient> to = reminders.activeMember(clubId, id);
            if (to.isEmpty()) {
                inactive++;
                continue;
            }
            Ledger ledger = new Ledger(all.getOrDefault(id, LedgerRows.EMPTY));
            if (ledger.owedCents() <= 0) {
                nothing++;
                continue;
            }
            Optional<Instant> last = reminders.lastReminder(id);
            if (last.isPresent() && last.get().isAfter(now.minus(MIN_GAP))) {
                recently++;
                continue;
            }
            UUID reminderId = tx.execute(s -> {
                UUID created = reminders.insert(clubId, id, ledger.owedCents(), ledger.overdueCents(today), actor.memberId());
                audit.record(clubId, actor.memberId(), "finance.reminder_sent", "member", id,
                        Map.of("owedCents", String.valueOf(ledger.owedCents())));
                return created;
            });
            planned.add(new Planned(reminderId, to.get(), ledger));
        }
        if (!planned.isEmpty()) {
            push.notify(Topic.PAYMENTS, planned.stream().map(p -> p.to().id()).toList(), "Payment reminder",
                    "You have club fees to pay. Tap to see what's due.", "/money");
            String clubName = club.current().name();
            background.execute(() -> planned.forEach(p -> email(clubName, today, p)));
        }
        return new Result(planned.size(), recently, nothing, inactive);
    }

    public List<Reminder> recent() {
        return reminders.recent(club.clubId(), 50).stream()
                .map(r -> new Reminder(r.id(), r.memberId(), r.memberName(), r.owedCents(), r.overdueCents(),
                        r.emailStatus(), r.createdAt()))
                .toList();
    }

    private void email(String clubName, LocalDate today, Planned p) {
        boolean sent = false;
        try {
            mail.send(new MailGateway.Email(p.to().email(), clubName + ": payment reminder",
                    text(clubName, today, p), null));
            sent = true;
        } catch (RuntimeException e) {
            log.warn("Payment reminder email {} failed: {}", p.reminderId(), e.getMessage());
        }
        try {
            reminders.emailResult(p.reminderId(), sent);
        } catch (RuntimeException e) {
            log.error("Couldn't record payment reminder {}", p.reminderId(), e);
        }
    }

    String text(String clubName, LocalDate today, Planned p) {
        StringBuilder out = new StringBuilder("Hi ").append(p.to().displayName()).append(",\n\n")
                .append("This is a reminder from ").append(clubName).append(" that you have ")
                .append(Money.format(p.ledger().owedCents())).append(" to pay");
        long overdue = p.ledger().overdueCents(today);
        if (overdue > 0) {
            out.append(", of which ").append(Money.format(overdue)).append(" is overdue");
        }
        out.append(":\n\n");
        for (Ledger.ChargeState c : p.ledger().charges()) {
            if (c.outstandingCents() > 0) {
                out.append("- ").append(c.charge().description()).append(" (").append(c.charge().reference()).append("): ")
                        .append(Money.format(c.outstandingCents()));
                if (c.charge().dueDate() != null) {
                    out.append(c.overdue(today) ? ", was due " : ", due ").append(DAY.format(c.charge().dueDate()));
                }
                out.append("\n");
            }
        }
        out.append("\nSee the details and how to pay in the app:\n").append(baseUrl).append("/money\n\n")
                .append("If you've already paid, thank you: the treasurer will record it soon.\n");
        return out.toString();
    }
}
