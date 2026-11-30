package sg.hawkscc.platform.notify;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Expo's push API (https://docs.expo.dev/push-notifications/sending-notifications/). Expo passes
 * messages on to Apple and Google. Ten-second timeouts; a busy or failing Expo is retried twice
 * with backoff, then the batch is reported as failed (the caller logs and records it).
 */
public class ExpoPushGateway implements PushGateway {

    public record Ticket(String status, String message, Map<String, Object> details) {
    }

    public record Tickets(List<Ticket> data) {
    }

    private final RestClient http;

    public ExpoPushGateway(String accessToken) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        String token = accessToken == null ? "" : accessToken.strip();
        this.http = RestClient.builder().baseUrl("https://exp.host").requestFactory(factory)
                .defaultHeaders(h -> {
                    h.setAccept(List.of(MediaType.APPLICATION_JSON));
                    if (!token.isEmpty()) {
                        h.setBearerAuth(token);
                    }
                }).build();
    }

    @Override
    public List<Outcome> send(List<Message> messages) {
        List<Map<String, Object>> body = new ArrayList<>();
        for (Message m : messages) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("to", m.token());
            item.put("title", m.title());
            item.put("body", m.body());
            item.put("sound", "default");
            item.put("data", m.data());
            body.add(item);
        }
        Tickets tickets = call(body);
        List<Ticket> data = tickets == null || tickets.data() == null ? List.of() : tickets.data();
        List<Outcome> out = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            String token = messages.get(i).token();
            Ticket t = i < data.size() ? data.get(i) : null;
            if (t != null && "ok".equals(t.status())) {
                out.add(new Outcome(token, true, false, null));
            } else {
                Object detail = t == null || t.details() == null ? null : t.details().get("error");
                String error = detail != null ? detail.toString() : t != null && t.message() != null ? t.message() : "no ticket";
                out.add(new Outcome(token, false, "DeviceNotRegistered".equals(error), error));
            }
        }
        return out;
    }

    private Tickets call(Object body) {
        RuntimeException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                sleep(attempt * 2000L);
            }
            try {
                return http.post().uri("/--/api/v2/push/send").contentType(MediaType.APPLICATION_JSON).body(body)
                        .retrieve().body(Tickets.class);
            } catch (HttpClientErrorException e) {
                if (e.getStatusCode().value() != 429) {
                    throw new IllegalStateException("Expo push refused the request: " + e.getStatusCode().value(), e);
                }
                last = e;
            } catch (RestClientException e) {
                last = e;
            }
        }
        throw new IllegalStateException("Couldn't send through Expo push: " + last.getMessage(), last);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
