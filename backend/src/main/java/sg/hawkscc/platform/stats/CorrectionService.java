package sg.hawkscc.platform.stats;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import sg.hawkscc.platform.audit.AuditLog;
import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.stats.domain.Corrections;
import sg.hawkscc.platform.stats.persistence.CorrectionRepository;
import sg.hawkscc.platform.stats.persistence.CorrectionRepository.CorrectionRow;

/**
 * A stats admin correcting an imported figure (CR-7), e.g. a scorer's typo the source won't fix.
 * The import stays untouched; the correction is applied when stats are read, every change is
 * audited, and withdrawing a correction brings the imported figure back.
 */
@Service
public class CorrectionService {

    private final CorrectionRepository repo;
    private final AuditLog audit;
    private final ClubContext club;
    private final TransactionTemplate tx;

    public CorrectionService(CorrectionRepository repo, AuditLog audit, ClubContext club, TransactionTemplate tx) {
        this.repo = repo;
        this.audit = audit;
        this.club = club;
        this.tx = tx;
    }

    /** @param field the figure as the API names it, e.g. "batting.runs", or as stored, e.g. "bat_runs" */
    public StatsViews.Correction correct(String actorId, UUID playerId, UUID competitionId, String field, Integer value,
                                         String reason) {
        if (playerId == null || competitionId == null) {
            throw new IllegalArgumentException("Say which player and competition.");
        }
        String column = column(field);
        if (value == null || value < 0) {
            throw new IllegalArgumentException("The corrected figure must be 0 or more.");
        }
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty() || why.length() > 500) {
            throw new IllegalArgumentException("Give a reason (up to 500 characters), e.g. where the right figure comes from.");
        }
        UUID clubId = club.clubId();
        if (!repo.hasLine(clubId, playerId, competitionId)) {
            throw new NotFoundException("That player has no imported figures in that competition.");
        }
        UUID id = tx.execute(s -> {
            repo.withdrawLive(playerId, competitionId, column, actorId);
            UUID created = repo.insert(clubId, playerId, competitionId, column, value, why, actorId);
            audit.record(clubId, member(actorId), "stats.corrected", "player", playerId, Map.of(
                    "competitionId", competitionId.toString(), "field", Corrections.apiField(column),
                    "value", String.valueOf(value), "reason", why));
            return created;
        });
        return view(repo.find(clubId, id).orElseThrow());
    }

    /** Withdraws a correction: the imported figure counts again. */
    public StatsViews.Correction withdraw(String actorId, UUID id) {
        UUID clubId = club.clubId();
        CorrectionRow row = repo.find(clubId, id).orElseThrow(() -> new NotFoundException("No such correction."));
        if (row.withdrawnAt() != null) {
            throw new ConflictException("This correction was already withdrawn.");
        }
        tx.executeWithoutResult(s -> {
            repo.withdraw(id, actorId);
            audit.record(clubId, member(actorId), "stats.correction_withdrawn", "player", row.playerId(), Map.of(
                    "correctionId", id.toString(), "field", Corrections.apiField(row.field())));
        });
        return view(repo.find(clubId, id).orElseThrow());
    }

    /** Every correction, newest first, including withdrawn ones; {@code playerId} null for all players. */
    public List<StatsViews.Correction> history(UUID playerId) {
        return repo.history(club.clubId(), playerId).stream().map(CorrectionService::view).toList();
    }

    static String column(String field) {
        if (field == null) {
            throw new IllegalArgumentException("Say which figure to correct.");
        }
        String f = field.strip();
        for (String c : Corrections.FIELDS) {
            if (c.equals(f) || Corrections.apiField(c).equals(f)) {
                return c;
            }
        }
        throw new IllegalArgumentException("Can't correct \"" + f + "\". Rates are worked out from the counts; correct a count instead.");
    }

    private static UUID member(String actorId) {
        try {
            return UUID.fromString(actorId);
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    private static StatsViews.Correction view(CorrectionRow r) {
        return new StatsViews.Correction(r.id(), r.playerId(), r.playerName(), r.competitionId(), r.competitionName(),
                Corrections.apiField(r.field()), r.value(), r.reason(), r.createdAt(), r.withdrawnAt() == null);
    }
}
