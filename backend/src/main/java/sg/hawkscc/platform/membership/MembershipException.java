package sg.hawkscc.platform.membership;

import org.springframework.http.HttpStatus;

/** A refusal with a message the user can act on, returned as a problem detail. */
public class MembershipException extends RuntimeException {

    private final HttpStatus status;

    MembershipException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
