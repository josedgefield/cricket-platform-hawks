package sg.hawkscc.platform.notify;

import org.springframework.http.HttpStatus;

/** A refusal with a message the user can act on, returned as a problem detail. */
public class NotifyException extends RuntimeException {

    private final HttpStatus status;

    NotifyException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    static NotifyException badRequest(String message) {
        return new NotifyException(HttpStatus.BAD_REQUEST, message);
    }
}
