package sg.hawkscc.platform.notify;

import java.util.List;
import java.util.Map;

/** Hands messages to the push service (Expo in production). */
public interface PushGateway {

    record Message(String token, String title, String body, Map<String, String> data) {
    }

    /** How one message went. {@code unregistered} means the app is gone from that phone: stop sending to it. */
    record Outcome(String token, boolean ok, boolean unregistered, String error) {
    }

    /** Sends up to 100 messages; one outcome per message, in order. Throws if the whole request failed. */
    List<Outcome> send(List<Message> messages);
}
