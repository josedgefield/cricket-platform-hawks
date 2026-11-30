package sg.hawkscc.platform.matches.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.matches.CalendarService;

/** Your fixtures in your phone's calendar. */
@RestController
class CalendarController {

    private final CalendarService calendar;

    CalendarController(CalendarService calendar) {
        this.calendar = calendar;
    }

    @GetMapping("/api/me/calendar")
    CalendarService.Feed status(@AuthenticationPrincipal CurrentMember me) {
        return calendar.status(me);
    }

    /** A new subscription link (shown once); any earlier link stops working. */
    @PostMapping("/api/me/calendar")
    CalendarService.Feed create(@AuthenticationPrincipal CurrentMember me) {
        return calendar.create(me);
    }

    @DeleteMapping("/api/me/calendar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void turnOff(@AuthenticationPrincipal CurrentMember me) {
        calendar.turnOff(me);
    }

    /** What calendar apps fetch. Public, because they can't sign in: the secret link is the key. */
    @GetMapping("/api/calendar/{token}.ics")
    ResponseEntity<String> feed(@PathVariable String token) {
        return calendar.calendar(token)
                .map(ics -> ResponseEntity.ok().contentType(MediaType.parseMediaType("text/calendar; charset=utf-8")).body(ics))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
