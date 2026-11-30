package sg.hawkscc.platform.privacy.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.IdentityException;
import sg.hawkscc.platform.privacy.PrivacyException;
import sg.hawkscc.platform.privacy.PrivacyService;

/** Download my data, ask to be erased, and support's queue of erasure requests. */
@RestController
class PrivacyController {

    record Reason(String reason) {
    }

    record Note(String note) {
    }

    private final PrivacyService privacy;

    PrivacyController(PrivacyService privacy) {
        this.privacy = privacy;
    }

    @GetMapping("/api/me/data")
    ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal CurrentMember me) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"hawks-my-data.json\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(privacy.export(me));
    }

    @GetMapping("/api/me/privacy-requests")
    List<PrivacyService.Request> mine(@AuthenticationPrincipal CurrentMember me) {
        return privacy.myRequests(me);
    }

    @PostMapping("/api/me/privacy-requests")
    @ResponseStatus(HttpStatus.CREATED)
    PrivacyService.Request request(@AuthenticationPrincipal CurrentMember me, @RequestBody(required = false) Reason body) {
        return privacy.requestErasure(me, body == null ? null : body.reason());
    }

    @GetMapping("/api/admin/privacy-requests")
    List<PrivacyService.Request> list(@AuthenticationPrincipal CurrentMember me,
                                      @RequestParam(required = false) String status) {
        return privacy.requests(me, status);
    }

    @PostMapping("/api/admin/privacy-requests/{id}/complete")
    PrivacyService.Request complete(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                    @RequestBody(required = false) Note body) {
        return privacy.complete(me, id, body == null ? null : body.note());
    }

    @PostMapping("/api/admin/privacy-requests/{id}/decline")
    PrivacyService.Request decline(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id,
                                   @RequestBody(required = false) Note body) {
        return privacy.decline(me, id, body == null ? null : body.note());
    }

    @ExceptionHandler(PrivacyException.class)
    ProblemDetail refused(PrivacyException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }

    /** E.g. erasing the last superuser: identity explains why. */
    @ExceptionHandler(IdentityException.class)
    ProblemDetail identity(IdentityException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The request couldn't be read. Check the details and try again.");
    }
}
