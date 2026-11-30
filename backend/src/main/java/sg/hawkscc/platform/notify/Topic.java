package sg.hawkscc.platform.notify;

import java.util.Arrays;
import java.util.Optional;

/** What a push notification is about; members can turn each one off. */
public enum Topic {
    NOTICES("notices", "New club notices"),
    TEAM("team", "You're picked in the team"),
    FIXTURE_CHANGES("fixture_changes", "Cancelled matches"),
    PAYMENTS("payments", "Payment reminders");

    private final String code;
    private final String label;

    Topic(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    static Optional<Topic> fromCode(String code) {
        return Arrays.stream(values()).filter(t -> t.code.equals(code)).findFirst();
    }
}
