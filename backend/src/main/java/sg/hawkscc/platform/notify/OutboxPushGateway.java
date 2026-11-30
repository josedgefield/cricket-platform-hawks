package sg.hawkscc.platform.notify;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps messages in memory and logs them, for local development and tests. Nothing leaves the server. */
public class OutboxPushGateway implements PushGateway {

    private static final Logger log = LoggerFactory.getLogger(OutboxPushGateway.class);
    private static final int KEEP = 500;

    /** Tokens containing this are reported as uninstalled, so tests can check the clean-up. */
    public static final String GONE = "Gone";

    private final List<Message> sent = Collections.synchronizedList(new ArrayList<>());

    @Override
    public List<Outcome> send(List<Message> messages) {
        List<Outcome> out = new ArrayList<>();
        for (Message m : messages) {
            log.info("Push (not sent, outbox): {} | {}", m.title(), m.body());
            synchronized (sent) {
                sent.add(m);
                if (sent.size() > KEEP) {
                    sent.removeFirst();
                }
            }
            boolean gone = m.token().contains(GONE);
            out.add(new Outcome(m.token(), !gone, gone, gone ? "DeviceNotRegistered" : null));
        }
        return out;
    }

    public List<Message> sentTo(String token) {
        synchronized (sent) {
            return sent.stream().filter(m -> m.token().equals(token)).toList();
        }
    }
}
