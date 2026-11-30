package sg.hawkscc.platform.stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.stats.domain.Overs;
import sg.hawkscc.platform.stats.domain.Source;
import sg.hawkscc.platform.stats.domain.Corrections;
import sg.hawkscc.platform.stats.domain.StatLine;
import sg.hawkscc.platform.stats.domain.StatsCalculator;
import sg.hawkscc.platform.stats.persistence.StatsRepository;
import sg.hawkscc.platform.stats.persistence.CorrectionRepository;
import sg.hawkscc.platform.stats.persistence.StatsRepository.PlayerStatsRow;

@Service
public class StatsQueryService {

    private final StatsRepository repo;
    private final CorrectionRepository corrections;
    private final ClubContext club;

    public StatsQueryService(StatsRepository repo, CorrectionRepository corrections, ClubContext club) {
        this.repo = repo;
        this.corrections = corrections;
        this.club = club;
    }

    /** One imported line with the club's corrections applied, and which columns they changed. */
    private record Line(PlayerStatsRow row, List<String> corrected) {
    }

    private List<Line> lines(Source source, UUID competitionId) {
        Map<CorrectionRepository.Key, Map<String, Integer>> fixes = corrections.live(club.clubId());
        List<Line> out = new ArrayList<>();
        for (PlayerStatsRow r : repo.playerStats(club.clubId(), source, competitionId)) {
            Map<String, Integer> f = fixes.get(new CorrectionRepository.Key(r.playerId(), r.competitionId()));
            if (f == null) {
                out.add(new Line(r, List.of()));
            } else {
                // A corrected count is no longer "recovered": the admin's figure replaces it.
                List<String> recovered = r.recovered().stream().filter(c -> !f.containsKey(c)).toList();
                out.add(new Line(new PlayerStatsRow(r.playerId(), r.displayName(), r.source(), r.competitionId(),
                        Corrections.apply(r.line(), f), recovered), List.copyOf(f.keySet())));
            }
        }
        return out;
    }

    /**
     * Per-player stats, one source or all of them combined.
     *
     * @param source        null for all sources
     * @param competitionId null for every competition
     */
    public List<StatsViews.PlayerStats> players(Source source, UUID competitionId) {
        Map<UUID, List<Line>> byPlayer = new LinkedHashMap<>();
        for (Line line : lines(source, competitionId)) {
            byPlayer.computeIfAbsent(line.row().playerId(), id -> new ArrayList<>()).add(line);
        }
        return byPlayer.values().stream().map(StatsQueryService::toView).toList();
    }

    /** Throws NotFoundException when the club has no stats for this player. */
    public StatsViews.PlayerProfile profile(UUID playerId) {
        List<Line> rows = lines(null, null).stream().filter(l -> l.row().playerId().equals(playerId)).toList();
        if (rows.isEmpty()) {
            throw new NotFoundException("Player " + playerId + " not found");
        }
        Map<UUID, List<Line>> byCompetition = new LinkedHashMap<>();
        for (Line line : rows) {
            byCompetition.computeIfAbsent(line.row().competitionId(), id -> new ArrayList<>()).add(line);
        }
        List<StatsViews.CompetitionStats> perCompetition = new ArrayList<>();
        for (StatsViews.Competition c : competitions()) {
            List<Line> inIt = byCompetition.get(c.id());
            if (inIt != null) {
                perCompetition.add(new StatsViews.CompetitionStats(c, toView(inIt)));
            }
        }
        return new StatsViews.PlayerProfile(playerId, rows.getFirst().row().displayName(), toView(rows), perCompetition);
    }

    public List<StatsViews.Competition> competitions() {
        return repo.competitions(club.clubId()).stream()
                .map(c -> new StatsViews.Competition(c.id(), c.source().code(), c.name(), c.season(), c.externalId()))
                .toList();
    }

    public List<StatsViews.Standing> standings(UUID competitionId) {
        repo.findCompetition(club.clubId(), competitionId)
                .orElseThrow(() -> new NotFoundException("Competition " + competitionId + " not found"));
        return repo.standings(club.clubId(), competitionId).stream()
                .map(s -> new StatsViews.Standing(s.group(), s.position(), s.team(), s.clubTeam(), s.matches(),
                        s.won(), s.lost(), s.drawn(), s.tied(), s.noResult(), s.points(), s.netRunRate(),
                        s.runsFor(), s.runsAgainst(), s.lastFive()))
                .toList();
    }

    public List<StatsViews.SourceStatus> sources() {
        var known = repo.sourceStatuses(club.clubId());
        List<StatsViews.SourceStatus> out = new ArrayList<>();
        for (Source s : List.of(Source.SCA, Source.CRICHEROES)) {
            out.add(known.stream().filter(k -> k.source() == s).findFirst()
                    .map(k -> new StatsViews.SourceStatus(s.code(), k.lastSucceededAt(), k.lastRunAt(),
                            k.lastRunStatus(), k.lastError()))
                    .orElse(new StatsViews.SourceStatus(s.code(), null, null, null, null)));
        }
        return out;
    }

    /** "bat_balls" → "batting.balls", matching the JSON field names. */
    private static StatsViews.PlayerStats toView(List<Line> lines) {
        List<PlayerStatsRow> rows = lines.stream().map(Line::row).toList();
        // Each row is one (competition, source) line for this player; StatsCalculator.combine adds
        // them up per category (see its rules), and coverage says which sources each total includes.
        StatLine s = StatsCalculator.combine(rows.stream().map(PlayerStatsRow::line).toList());
        List<String> sources = rows.stream().map(r -> r.source().code()).distinct().toList();
        var b = s.batting();
        var w = s.bowling();
        var f = s.fielding();
        return new StatsViews.PlayerStats(
                rows.getFirst().playerId(),
                rows.getFirst().displayName(),
                sources,
                s.matches(),
                b.isUnknown() ? null : new StatsViews.Batting(b.inns(), b.notOuts(), b.runs(), b.balls(),
                        b.highScore(), b.fours(), b.sixes(), StatsCalculator.battingAverage(s),
                        StatsCalculator.strikeRate(s)),
                w.isUnknown() ? null : new StatsViews.Bowling(w.inns(), Overs.format(w.balls()), w.balls(),
                        w.maidens(), w.runs(), w.wickets(), StatsCalculator.bowlingAverage(s),
                        StatsCalculator.economy(s), StatsCalculator.bowlingStrikeRate(s)),
                f.isUnknown() ? null : new StatsViews.Fielding(f.catches(), f.stumpings(), f.runOuts(),
                        StatsCalculator.fieldingDismissals(s)),
                rows.stream().flatMap(r -> r.recovered().stream()).map(Corrections::apiField)
                        .distinct().sorted().toList(),
                new StatsViews.Coverage(
                        covered(rows, l -> !l.batting().isUnknown()),
                        covered(rows, l -> !l.bowling().isUnknown()),
                        covered(rows, l -> !l.fielding().isUnknown())),
                lines.stream().flatMap(l -> l.corrected().stream()).map(Corrections::apiField)
                        .distinct().sorted().toList());
    }

    private static List<String> covered(List<PlayerStatsRow> rows, java.util.function.Predicate<StatLine> listed) {
        return rows.stream().filter(r -> listed.test(r.line())).map(r -> r.source().code()).distinct().toList();
    }
}
