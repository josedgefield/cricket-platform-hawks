package sg.hawkscc.platform.comms.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import sg.hawkscc.platform.comms.FeedbackService;
import sg.hawkscc.platform.identity.CurrentMember;

/** Feedback: any member sends it; admins read it at /api/admin/feedback. */
@RestController
class FeedbackController {

    private final FeedbackService feedback;

    FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    record NewFeedback(@NotBlank String category, @NotBlank @Size(max = 3000) String body, Boolean anonymous) {
    }

    record Status(@NotBlank String status) {
    }

    /** category: app, club or other. With anonymous, your name isn't stored at all. */
    @PostMapping("/api/feedback")
    @ResponseStatus(HttpStatus.CREATED)
    void send(@AuthenticationPrincipal CurrentMember me, @Valid @RequestBody NewFeedback body) {
        feedback.send(me, body.category(), body.body(), Boolean.TRUE.equals(body.anonymous()));
    }

    @GetMapping("/api/admin/feedback")
    List<FeedbackService.Item> list(@RequestParam(required = false) String status) {
        return feedback.list(status);
    }

    /** new, read or done */
    @PutMapping("/api/admin/feedback/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setStatus(@AuthenticationPrincipal CurrentMember me, @PathVariable UUID id, @Valid @RequestBody Status body) {
        feedback.setStatus(me, id, body.status());
    }
}
