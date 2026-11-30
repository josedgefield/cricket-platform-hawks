package sg.hawkscc.platform.notify;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import sg.hawkscc.platform.club.ClubContext;
import sg.hawkscc.platform.identity.CurrentMember;
import sg.hawkscc.platform.identity.MemberErased;

/**
 * Push notifications to members' phones (docs/07). Members register each phone and can turn
 * topics off. Sending happens in the background: a slow or failing push service never delays or
 * breaks the notice, team or cancellation that caused it. Each send is summarised in push_sends.
 * Messages carry a title and a short preview only; the full text stays in the app.
 */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);
    private static final Pattern TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[A-Za-z0-9_-]{10,200}]$");
    private static final int BATCH = 100;
    private static final int PREVIEW = 150;

    public record Setting(String topic, String label, boolean enabled) {
    }

    public record Settings(int devices, List<Setting> topics) {
    }

    private final PushRepository repo;
    private final PushGateway gateway;
    private final ClubContext club;
    private final Executor background;

    public PushService(PushRepository repo, PushGateway gateway, ClubContext club,
                       @Value("${hawks.push.in-background:true}") boolean inBackground) {
        this.repo = repo;
        this.gateway = gateway;
        this.club = club;
        this.background = inBackground ? task -> Thread.ofVirtual().name("push").start(task) : Runnable::run;
    }

    // ---------- a member's phones and settings ----------

    public void registerDevice(CurrentMember me, String token, String platform) {
        String t = token == null ? "" : token.strip();
        if (!TOKEN.matcher(t).matches()) {
            throw NotifyException.badRequest("That isn't a push token from the Hawks app.");
        }
        String p = platform == null ? "" : platform.strip().toLowerCase();
        if (!p.equals("ios") && !p.equals("android")) {
            throw NotifyException.badRequest("Platform must be ios or android.");
        }
        repo.saveDevice(club.clubId(), me.memberId(), t, p);
    }

    /** On sign-out, or when the member turns notifications off on that phone. */
    public void unregisterDevice(CurrentMember me, String token) {
        if (token != null) {
            repo.disableDevice(me.memberId(), token.strip(), "signed out");
        }
    }

    public Settings settings(CurrentMember me) {
        Map<String, Boolean> saved = repo.settings(me.memberId());
        List<Setting> topics = new ArrayList<>();
        for (Topic t : Topic.values()) {
            topics.add(new Setting(t.code(), t.label(), saved.getOrDefault(t.code(), true)));
        }
        return new Settings(repo.activeDevices(me.memberId()), topics);
    }

    public Settings updateSettings(CurrentMember me, Map<String, Boolean> changes) {
        if (changes == null || changes.isEmpty()) {
            throw NotifyException.badRequest("Nothing to change.");
        }
        changes.forEach((code, enabled) -> {
            Topic topic = Topic.fromCode(code).orElseThrow(() -> NotifyException.badRequest("Unknown topic: " + code));
            if (enabled == null) {
                throw NotifyException.badRequest("Say on or off for " + topic.label() + ".");
            }
            repo.saveSetting(me.memberId(), topic.code(), enabled);
        });
        return settings(me);
    }

    @EventListener
    void on(MemberErased erased) {
        repo.forget(erased.memberId());
    }

    // ---------- sending ----------

    /**
     * Notifies members about something in the app. {@code members} null means every active member.
     * {@code path} is where tapping the notification opens, e.g. "/notices/{id}". Never throws.
     */
    public void notify(Topic topic, Collection<UUID> members, String title, String body, String path) {
        UUID clubId = club.clubId();
        List<UUID> to = members == null ? null : List.copyOf(members);
        if (to != null && to.isEmpty()) {
            return;
        }
        String preview = preview(body);
        try {
            background.execute(() -> send(clubId, topic, to, title, preview, path));
        } catch (RuntimeException e) {
            log.error("Couldn't start sending push notifications for {}", topic.code(), e);
        }
    }

    private void send(UUID clubId, Topic topic, List<UUID> members, String title, String body, String path) {
        UUID sendId = null;
        int sent = 0;
        int failed = 0;
        String error = null;
        try {
            List<String> tokens = repo.tokens(clubId, topic.code(), members);
            if (tokens.isEmpty()) {
                return;
            }
            sendId = repo.startSend(clubId, topic.code(), title, tokens.size());
            for (int i = 0; i < tokens.size(); i += BATCH) {
                List<PushGateway.Message> batch = tokens.subList(i, Math.min(tokens.size(), i + BATCH)).stream()
                        .map(t -> new PushGateway.Message(t, title, body, Map.of("path", path))).toList();
                try {
                    for (PushGateway.Outcome o : gateway.send(batch)) {
                        if (o.ok()) {
                            sent++;
                        } else {
                            failed++;
                            if (o.unregistered()) {
                                repo.disableToken(o.token(), "app removed");
                            }
                        }
                    }
                } catch (RuntimeException e) {
                    failed += batch.size();
                    error = e.getMessage();
                    log.warn("Push batch for {} failed: {}", topic.code(), e.getMessage());
                }
            }
        } catch (RuntimeException e) {
            error = e.getMessage();
            log.error("Sending push notifications for {} stopped early", topic.code(), e);
        } finally {
            if (sendId != null) {
                try {
                    repo.finishSend(sendId, sent, failed, error);
                } catch (RuntimeException e) {
                    log.error("Couldn't record push send {}", sendId, e);
                }
                log.info("Push {} '{}': {} sent, {} failed", topic.code(), title, sent, failed);
            }
        }
    }

    static String preview(String body) {
        if (body == null) {
            return "";
        }
        String flat = body.strip().replaceAll("\\s+", " ");
        return flat.length() <= PREVIEW ? flat : flat.substring(0, PREVIEW - 1).stripTrailing() + "…";
    }
}
