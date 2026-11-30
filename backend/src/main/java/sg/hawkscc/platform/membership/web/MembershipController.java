package sg.hawkscc.platform.membership.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.membership.MembershipException;
import sg.hawkscc.platform.membership.MembershipService;

/** Seasons and memberships: admins manage them under /api/admin; members see their own. */
@RestController
class MembershipController {

    record NewSeason(String label, LocalDate startsOn, LocalDate endsOn) {
    }

    record Membership(String type, String status, String note) {
    }

    private final MembershipService memberships;

    MembershipController(MembershipService memberships) {
        this.memberships = memberships;
    }

    @GetMapping("/api/me/memberships")
    List<MembershipService.MyMembership> mine(@AuthenticationPrincipal CurrentMember me) {
        return memberships.mine(me);
    }

    @GetMapping("/api/admin/seasons")
    List<MembershipService.Season> seasons() {
        return memberships.seasons();
    }

    @PostMapping("/api/admin/seasons")
    @ResponseStatus(HttpStatus.CREATED)
    MembershipService.Season create(@AuthenticationPrincipal CurrentMember me, @RequestBody NewSeason body) {
        return memberships.createSeason(me, body.label(), body.startsOn(), body.endsOn());
    }

    @GetMapping("/api/admin/seasons/{seasonId}/memberships")
    MembershipService.Roster roster(@PathVariable UUID seasonId) {
        return memberships.roster(seasonId);
    }

    @PutMapping("/api/admin/seasons/{seasonId}/memberships/{memberId}")
    MembershipService.Roster set(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID seasonId,
                                 @PathVariable UUID memberId, @RequestBody Membership body) {
        return memberships.set(me, seasonId, memberId, body.type(), body.status(), body.note());
    }

    @DeleteMapping("/api/admin/seasons/{seasonId}/memberships/{memberId}")
    MembershipService.Roster remove(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID seasonId,
                                    @PathVariable UUID memberId) {
        return memberships.remove(me, seasonId, memberId);
    }

    @ExceptionHandler(MembershipException.class)
    ProblemDetail refused(MembershipException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The request couldn't be read. Check the details and try again.");
    }
}
