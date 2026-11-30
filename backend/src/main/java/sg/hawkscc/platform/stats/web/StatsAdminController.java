package sg.hawkscc.platform.stats.web;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.stats.CorrectionService;
import sg.hawkscc.platform.stats.StatsViews;
import sg.hawkscc.platform.stats.ImportPreview;
import sg.hawkscc.platform.stats.ImportResult;
import sg.hawkscc.platform.stats.PlayerLinkService;
import sg.hawkscc.platform.stats.StatsImportService;
import sg.hawkscc.platform.stats.domain.Source;
import sg.hawkscc.platform.stats.domain.StatKind;

/** Stats admin: create competitions and import source tables. Requires ROLE_STATS_ADMIN. */
@RestController
@RequestMapping("/api/admin/stats")
class StatsAdminController {

    private final StatsImportService imports;
    private final PlayerLinkService links;
    private final CorrectionService corrections;

    StatsAdminController(StatsImportService imports, PlayerLinkService links, CorrectionService corrections) {
        this.imports = imports;
        this.links = links;
        this.corrections = corrections;
    }

    record NewCorrection(UUID playerId, UUID competitionId, String field, Integer value, String reason) {
    }

    /**
     * Corrects one imported figure, e.g. {"field": "batting.runs", "value": 230, "reason": "Scorebook, 3 May"}.
     * A newer correction of the same figure replaces the older one; the import itself never changes.
     */
    @PostMapping("/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    StatsViews.Correction correct(@RequestBody NewCorrection body, Principal principal) {
        return corrections.correct(principal.getName(), body.playerId(), body.competitionId(), body.field(), body.value(),
                body.reason());
    }

    @GetMapping("/corrections")
    List<StatsViews.Correction> corrections(@RequestParam(required = false) UUID playerId) {
        return corrections.history(playerId);
    }

    @PostMapping("/corrections/{id}/withdraw")
    StatsViews.Correction withdraw(@PathVariable UUID id, Principal principal) {
        return corrections.withdraw(principal.getName(), id);
    }

    record NewLink(@NotBlank @Size(max = 120) String player, @NotBlank String source,
                   @NotBlank @Size(max = 120) String sourceName) {
    }

    /**
     * Says that a name as one source prints it is this player (e.g. CricHeroes "Puttur Shreyas"
     * is "Shreyas Puttur"), so their figures add up. Stats already stored under that name move
     * across; 409 if both have figures for the same competition.
     */
    @PostMapping(path = "/player-links", consumes = MediaType.APPLICATION_JSON_VALUE)
    PlayerLinkService.LinkResult link(@Valid @RequestBody NewLink body, Principal principal) {
        return links.link(body.player(), Source.fromCode(body.source()), body.sourceName(), principal.getName());
    }

    /** The same, for a whole list as CSV with the columns Player, Source and Source name. */
    @PostMapping(path = "/player-links", consumes = {"text/csv", MediaType.TEXT_PLAIN_VALUE})
    List<PlayerLinkService.LinkResult> linkAll(@RequestBody String csv, Principal principal) {
        return links.linkAll(csv, principal.getName());
    }

    record NewCompetition(@NotBlank String source, @NotBlank @Size(max = 120) String name,
                          @Size(max = 40) String season, @Size(max = 80) String externalId) {
    }

    record CreatedCompetition(UUID id) {
    }

    @PostMapping("/competitions")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedCompetition createCompetition(@Valid @RequestBody NewCompetition body) {
        return new CreatedCompetition(imports.ensureCompetition(Source.fromCode(body.source()), body.name().strip(),
                body.season(), body.externalId()));
    }

    /**
     * Import one leaderboard tab or a points table, sent as CSV or tab-separated text
     * (for example a table copied from the source website).
     *
     * @param kind       batting, bowling, fielding or standings
     * @param group      required for standings, e.g. "Supreme (league matches)"
     * @param origin     where it came from, e.g. the downloaded file name
     * @param capturedOn when the source page was captured
     */
    /** Reads the table and says what importing it would do. Saves nothing. */
    @PostMapping(path = "/competitions/{competitionId}/imports/{kind}/preview",
            consumes = {"text/csv", MediaType.TEXT_PLAIN_VALUE})
    ImportPreview preview(@PathVariable UUID competitionId, @PathVariable String kind, @RequestBody String content) {
        return imports.preview(competitionId, StatKind.fromCode(kind), content);
    }

    @PostMapping(path = "/competitions/{competitionId}/imports/{kind}",
            consumes = {"text/csv", MediaType.TEXT_PLAIN_VALUE})
    ImportResult importTable(@PathVariable UUID competitionId, @PathVariable String kind,
                             @RequestParam(required = false) String group,
                             @RequestParam(required = false) String origin,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                             LocalDate capturedOn,
                             @RequestBody String content, Principal principal) {
        StatKind statKind = StatKind.fromCode(kind);
        String actor = principal.getName();
        if (statKind == StatKind.STANDINGS) {
            return imports.importStandings(new StatsImportService.StandingsImport(competitionId, group, content,
                    origin, capturedOn, actor));
        }
        return imports.importLeaderboard(new StatsImportService.LeaderboardImport(competitionId, statKind, content,
                origin, capturedOn, actor));
    }
}
