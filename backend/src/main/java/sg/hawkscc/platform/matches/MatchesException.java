package sg.hawkscc.platform.matches;

import org.springframework.http.HttpStatus;

/** A refusal with a message the user can act on, returned as a problem detail. */
public class MatchesException extends RuntimeException {

    private final HttpStatus status;

    public MatchesException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    static MatchesException badRequest(String message) {
        return new MatchesException(HttpStatus.BAD_REQUEST, message);
    }

    static MatchesException forbidden(String message) {
        return new MatchesException(HttpStatus.FORBIDDEN, message);
    }

    static MatchesException conflict(String message) {
        return new MatchesException(HttpStatus.CONFLICT, message);
    }

    static MatchesException notFound(String what) {
        return new MatchesException(HttpStatus.NOT_FOUND, "No such " + what + ".");
    }
}
