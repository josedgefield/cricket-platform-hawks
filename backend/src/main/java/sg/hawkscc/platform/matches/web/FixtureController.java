package sg.hawkscc.platform.matches.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.matches.FixtureService;
import sg.hawkscc.platform.matches.FixtureViews;

/** Fixtures and results for every signed-in member, and their own availability. */
@RestController
@RequestMapping("/api/fixtures")
class FixtureController {

    private final FixtureService fixtures;

    FixtureController(FixtureService fixtures) {
        this.fixtures = fixtures;
    }

    record Availability(@NotBlank String status, @Size(max = 200) String note) {
    }

    /** Coming up, soonest first (today's match stays listed until 12 hours after it starts). */
    @GetMapping
    List<FixtureViews.Fixture> upcoming(@AuthenticationPrincipal CurrentMember me) {
        return fixtures.upcoming(me);
    }

    /** Played and cancelled matches, newest first. */
    @GetMapping("/past")
    List<FixtureViews.Fixture> past(@AuthenticationPrincipal CurrentMember me) {
        return fixtures.past(me);
    }

    @GetMapping("/{id}")
    FixtureViews.FixtureDetail detail(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id) {
        return fixtures.detail(me, id);
    }

    /** yes, maybe or no, with an optional note such as "can only bat". Closes when the match starts. */
    @PutMapping("/{id}/availability")
    FixtureViews.FixtureDetail answer(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                      @Valid @RequestBody Availability body) {
        return fixtures.answer(me, id, body.status(), body.note());
    }
}
