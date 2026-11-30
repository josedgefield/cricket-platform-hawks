package sg.hawkscc.platform.matches.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.matches.FixtureService;
import sg.hawkscc.platform.matches.FixtureViews;

/** Managing fixtures, results and team selection: admins and superusers (ROLE_ADMIN). */
@RestController
@RequestMapping("/api/admin/fixtures")
class FixtureAdminController {

    private final FixtureService fixtures;

    FixtureAdminController(FixtureService fixtures) {
        this.fixtures = fixtures;
    }

    /** {@code date} is YYYY-MM-DD and {@code time} HH:MM, both in the club's time zone. */
    record Details(@NotBlank @Size(max = 80) String competition, @NotBlank @Size(max = 80) String opponent,
                   @Size(max = 120) String venue, @Size(max = 500) String venueNotes, @Size(max = 500) String mapUrl,
                   @NotNull LocalDate date, @NotNull LocalTime time, String homeAway) {

        FixtureService.FixtureDetails toService() {
            return new FixtureService.FixtureDetails(competition, opponent, venue, venueNotes, mapUrl, date, time, homeAway);
        }
    }

    record Result(@NotBlank String outcome, @Size(max = 40) String hawksScore, @Size(max = 40) String opponentScore,
                  @Size(max = 300) String note) {
    }

    record Cancel(@NotBlank @Size(max = 200) String reason) {
    }

    record Pick(UUID memberId, String role) {
    }

    record Team(List<Pick> players, Boolean publish) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    FixtureViews.FixtureDetail create(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody Details body) {
        return fixtures.create(me, body.toService());
    }

    @PutMapping("/{id}")
    FixtureViews.FixtureDetail edit(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                    @Valid @RequestBody Details body) {
        return fixtures.edit(me, id, body.toService());
    }

    /** outcome: won, lost, tied or no_result. Recording again corrects it. */
    @PutMapping("/{id}/result")
    FixtureViews.FixtureDetail result(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                      @Valid @RequestBody Result body) {
        return fixtures.recordResult(me, id, new FixtureService.Result(body.outcome(), body.hawksScore(),
                body.opponentScore(), body.note()));
    }

    @PostMapping("/{id}/cancel")
    FixtureViews.FixtureDetail cancel(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                      @Valid @RequestBody Cancel body) {
        return fixtures.cancel(me, id, body.reason());
    }

    /**
     * Replaces the team. Roles: player, captain, wicketkeeper, twelfth. With {@code publish} true
     * members see it; false keeps it as a draft only admins see.
     */
    @PutMapping("/{id}/selection")
    FixtureViews.FixtureDetail select(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                      @RequestBody Team body) {
        List<FixtureService.Pick> picks = body.players() == null ? List.of()
                : body.players().stream().map(p -> new FixtureService.Pick(p.memberId(), p.role())).toList();
        return fixtures.select(me, id, picks, Boolean.TRUE.equals(body.publish()));
    }
}
