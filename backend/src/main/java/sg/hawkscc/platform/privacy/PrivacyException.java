package sg.hawkscc.platform.privacy;

import org.springframework.http.HttpStatus;

/** A refusal with a message the user can act on, returned as a problem detail. */
public class PrivacyException extends RuntimeException {

    private final HttpStatus status;

    PrivacyException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
