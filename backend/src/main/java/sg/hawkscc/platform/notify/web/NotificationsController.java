package sg.hawkscc.platform.notify.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.notify.NotifyException;
import sg.hawkscc.platform.notify.PushService;

/** Your phones and which push notifications you get. */
@RestController
class NotificationsController {

    record Device(String token, String platform) {
    }

    private final PushService push;

    NotificationsController(PushService push) {
        this.push = push;
    }

    @PostMapping("/api/me/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@AuthenticationPrincipal CurrentMember me, @RequestBody Device device) {
        push.registerDevice(me, device.token(), device.platform());
    }

    /** The token goes in the body: it's a secret-ish identifier and shouldn't sit in access logs. */
    @DeleteMapping("/api/me/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unregister(@AuthenticationPrincipal CurrentMember me, @RequestBody Device device) {
        push.unregisterDevice(me, device.token());
    }

    @GetMapping("/api/me/notifications")
    PushService.Settings settings(@AuthenticationPrincipal CurrentMember me) {
        return push.settings(me);
    }

    @PutMapping("/api/me/notifications")
    PushService.Settings update(@AuthenticationPrincipal CurrentMember me, @RequestBody Map<String, Boolean> changes) {
        return push.updateSettings(me, changes);
    }

    @ExceptionHandler(NotifyException.class)
    ProblemDetail refused(NotifyException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "The request couldn't be read. Check the details and try again.");
        p.setProperty("errors", List.of());
        return p;
    }
}
