package sg.hawkscc.platform.finance;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.finance.FinanceRepository.MemberRef;
import sg.hawkscc.platform.finance.domain.Ledger;
import sg.hawkscc.platform.finance.domain.LedgerRows;

/**
 * Finance reports as CSV for the treasurer (docs/05 §6): balances with overdue amounts by age,
 * and every ledger row. Figures come from the same ledger calculation as the app.
 */
@Service
public class FinanceReports {

    private final FinanceRepository repo;
    private final ClubContext club;
    private final Clock clock;
    private final ZoneId zone;

    public FinanceReports(FinanceRepository repo, ClubContext club, Clock clock,
                          @Value("${hawks.timezone:Asia/Singapore}") String zone) {
        this.repo = repo;
        this.club = club;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    /**
     * One row per member: balance, still owed, paid in advance, and the overdue part split by
     * how many days past due (0-30, 31-60, 61-90, over 90). Amounts in dollars with cents.
     */
    public String balancesCsv() {
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Map<UUID, LedgerRows> ledgers = repo.ledgers(club.clubId());
        StringBuilder out = new StringBuilder(
                "Member,Status,Balance (S$),Still owed (S$),Paid in advance (S$),Overdue 1-30 days,Overdue 31-60 days,"
                        + "Overdue 61-90 days,Overdue over 90 days,Unpaid charges\r\n");
        long[] totals = new long[8];
        for (MemberRef m : repo.members(club.clubId())) {
            Ledger ledger = new Ledger(ledgers.getOrDefault(m.id(), LedgerRows.EMPTY));
            long[] aged = new long[4];
            int open = 0;
            for (var c : ledger.charges()) {
                if (c.outstandingCents() > 0) {
                    open++;
                }
                if (c.overdue(today)) {
                    long days = ChronoUnit.DAYS.between(c.charge().dueDate(), today);
                    aged[days <= 30 ? 0 : days <= 60 ? 1 : days <= 90 ? 2 : 3] += c.outstandingCents();
                }
            }
            long[] row = {ledger.balanceCents(), ledger.owedCents(), ledger.unusedCents(), aged[0], aged[1], aged[2], aged[3], open};
            for (int i = 0; i < row.length; i++) {
                totals[i] += row[i];
            }
            out.append(csv(m.displayName())).append(',').append(m.status());
            for (int i = 0; i < 7; i++) {
                out.append(',').append(dollars(row[i]));
            }
            out.append(',').append(open).append("\r\n");
        }
        out.append("Total,");
        for (int i = 0; i < 7; i++) {
            out.append(',').append(dollars(totals[i]));
        }
        out.append(',').append(totals[7]).append("\r\n");
        return out.toString();
    }

    /** Every ledger row of every member, oldest first, with each member's running balance. */
    public String ledgerCsv() {
        Map<UUID, LedgerRows> ledgers = repo.ledgers(club.clubId());
        StringBuilder out = new StringBuilder("Date,Member,Type,Reference,Description,Amount (S$),Member balance after (S$)\r\n");
        record Line(java.time.Instant at, String text) {
        }
        List<Line> lines = new java.util.ArrayList<>();
        for (MemberRef m : repo.members(club.clubId())) {
            LedgerRows rows = ledgers.get(m.id());
            if (rows == null) {
                continue;
            }
            for (Ledger.Entry e : new Ledger(rows).statement(zone)) {
                lines.add(new Line(e.at(), e.date() + "," + csv(m.displayName()) + "," + e.kind().code() + ","
                        + csv(e.reference() == null ? "" : e.reference()) + "," + csv(e.description()) + ","
                        + dollars(e.amountCents()) + "," + dollars(e.balanceCents())));
            }
        }
        lines.sort(java.util.Comparator.comparing(Line::at));
        lines.forEach(l -> out.append(l.text()).append("\r\n"));
        return out.toString();
    }

    /** 123450 → "1234.50"; spreadsheets read it as a number. */
    static String dollars(long cents) {
        long abs = Math.abs(cents);
        return (cents < 0 ? "-" : "") + abs / 100 + "." + String.format("%02d", abs % 100);
    }

    /**
     * Quotes a text cell. A leading =, +, - or @ is prefixed with ' so a spreadsheet never runs
     * it as a formula (a name or reason someone typed could otherwise do that).
     */
    static String csv(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
