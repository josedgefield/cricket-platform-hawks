package sg.hawkscc.platform.notify;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import sg.hawkscc.platform.SignIn;
import sg.hawkscc.platform.TestcontainersConfiguration;
import sg.hawkscc.platform.identity.MailGateway;
import sg.hawkscc.platform.identity.OutboxMailGateway;

/** Phones, notification settings, and the pushes that notices, team announcements and cancellations send. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class NotificationsApiIntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @Value("${local.server.port}")
    int port;

    @Value("${hawks.identity.dev-superuser.email}")
    String superEmail;

    @Value("${hawks.identity.dev-superuser.password}")
    String superPassword;

    @Autowired
    MailGateway mail;

    @Autowired
    PushGateway pushGateway;

    RestClient http;
    String admin;

    @BeforeEach
    void setUp() {
        http = RestClient.create("http://localhost:" + port);
        admin = SignIn.token(http, superEmail, superPassword);
    }

    record Result(int status, Map<String, Object> body) {
        Object get(String key) {
            return body == null ? null : body.get(key);
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> fixture() {
            return (Map<String, Object>) get("fixture");
        }
    }

    private Result call(HttpMethod method, String path, String token, Object body) {
        var spec = http.method(method).uri(path).headers(h -> {
            if (token != null) {
                h.setBearerAuth(token);
            }
        });
        if (body != null) {
            spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.exchange((req, res) -> {
            Map<String, Object> parsed = null;
            if (res.getStatusCode().value() != 204 && res.getHeaders().getContentLength() != 0) {
                try {
                    parsed = res.bodyTo(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
                } catch (RuntimeException ignored) {
                    // an empty body
                }
            }
            return new Result(res.getStatusCode().value(), parsed);
        });
    }

    /** Invites a player and accepts. Returns {memberId, sessionToken}. */
    private String[] player(String name) {
        String email = name.toLowerCase().replace(' ', '.') + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.org";
        Result invited = call(HttpMethod.POST, "/api/admin/members", admin, Map.of("email", email, "displayName", name));
        assertThat(invited.status()).isEqualTo(201);
        Matcher m = TOKEN.matcher(((OutboxMailGateway) mail).sentTo(email).getLast().text());
        assertThat(m.find()).isTrue();
        Result accepted = call(HttpMethod.POST, "/api/auth/invitations/" + m.group(1) + "/accept", null,
                Map.of("password", "long enough phrase 42"));
        assertThat(accepted.status()).isEqualTo(200);
        return new String[] {(String) invited.get("id"), (String) accepted.get("token")};
    }

    private static String phone(String tag) {
        return "ExponentPushToken[" + tag + UUID.randomUUID().toString().replace("-", "") + "]";
    }

    private String withPhone(String[] p, String tag) {
        String token = phone(tag);
        assertThat(call(HttpMethod.POST, "/api/me/devices", p[1], Map.of("token", token, "platform", "ios")).status())
                .isEqualTo(204);
        return token;
    }

    private List<PushGateway.Message> pushes(String token) {
        return ((OutboxPushGateway) pushGateway).sentTo(token);
    }

    /** Pushes to this phone about one fixture. */
    private List<PushGateway.Message> about(String token, String fixtureId) {
        return pushes(token).stream().filter(m -> m.data().get("path").equals("/matches/" + fixtureId)).toList();
    }

    private void publishNotice(String title) {
        assertThat(call(HttpMethod.POST, "/api/admin/notices", admin, Map.of("title", title, "body", "Details for " + title,
                "pinned", false, "emailMembers", false, "requestKey", UUID.randomUUID().toString())).status()).isEqualTo(201);
    }

    @Test
    void phonesAreRegisteredAndSettingsDefaultToOn() {
        String[] p = player("Phone Owner");
        assertThat(call(HttpMethod.POST, "/api/me/devices", null, Map.of("token", phone("x"), "platform", "ios")).status())
                .isEqualTo(401);
        assertThat(call(HttpMethod.POST, "/api/me/devices", p[1], Map.of("token", "not-a-token", "platform", "ios")).status())
                .isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/me/devices", p[1], Map.of("token", phone("x"), "platform", "web")).status())
                .isEqualTo(400);

        String token = withPhone(p, "a");
        Result settings = call(HttpMethod.GET, "/api/me/notifications", p[1], null);
        assertThat(settings.get("devices")).isEqualTo(1);
        assertThat(settings.get("topics").toString()).contains("notices").doesNotContain("enabled=false");

        assertThat(call(HttpMethod.PUT, "/api/me/notifications", p[1], Map.of("gossip", false)).status()).isEqualTo(400);
        Result off = call(HttpMethod.PUT, "/api/me/notifications", p[1], Map.of("notices", false));
        assertThat(off.get("topics").toString()).contains("enabled=false");

        // Signing out of the phone stops it.
        assertThat(call(HttpMethod.DELETE, "/api/me/devices", p[1], Map.of("token", token)).status()).isEqualTo(204);
        assertThat(call(HttpMethod.GET, "/api/me/notifications", p[1], null).get("devices")).isEqualTo(0);
    }

    @Test
    void noticesArePushedToMembersWhoWantThem() {
        String[] keen = player("Keen Reader");
        String[] quiet = player("Quiet Reader");
        String keenPhone = withPhone(keen, "k");
        String quietPhone = withPhone(quiet, "q");
        call(HttpMethod.PUT, "/api/me/notifications", quiet[1], Map.of("notices", false));

        String title = "Nets moved " + UUID.randomUUID().toString().substring(0, 6);
        publishNotice(title);

        List<PushGateway.Message> got = pushes(keenPhone);
        assertThat(got).anySatisfy(m -> {
            assertThat(m.title()).isEqualTo(title);
            assertThat(m.body()).isEqualTo("New club notice. Tap to read it.");
            assertThat(m.data().get("path")).startsWith("/notices/");
        });
        assertThat(pushes(quietPhone)).noneMatch(m -> m.title().equals(title));
    }

    @Test
    void anUninstalledAppIsDroppedAfterThePushServiceSaysSo() {
        String[] p = player("Gone Phone");
        withPhone(p, OutboxPushGateway.GONE);
        publishNotice("Anyone there " + UUID.randomUUID().toString().substring(0, 6));
        assertThat(call(HttpMethod.GET, "/api/me/notifications", p[1], null).get("devices")).isEqualTo(0);
    }

    @Test
    void newlyPickedPlayersAndCancellationsArePushed() {
        String[] first = player("First Pick");
        String[] second = player("Second Pick");
        String firstPhone = withPhone(first, "f");
        String secondPhone = withPhone(second, "s");
        String opponent = "Push Rivals " + UUID.randomUUID().toString().substring(0, 6);
        Result created = call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("competition", "SCA Division 3",
                "opponent", opponent, "venue", "Kallang Cricket Field", "date",
                LocalDate.now(ZoneId.of("Asia/Singapore")).plusDays(5).toString(), "time", "09:30", "homeAway", "home"));
        String id = (String) created.fixture().get("id");

        // A draft team tells nobody.
        call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin,
                Map.of("players", List.of(Map.of("memberId", first[0], "role", "captain")), "publish", false));
        assertThat(about(firstPhone, id)).isEmpty();

        call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin,
                Map.of("players", List.of(Map.of("memberId", first[0], "role", "captain")), "publish", true));
        assertThat(about(firstPhone, id)).singleElement().satisfies(m -> {
            assertThat(m.title()).isEqualTo("You're in the team vs " + opponent);
            assertThat(m.body()).contains("09:30").contains("Kallang Cricket Field");
            assertThat(m.data().get("path")).isEqualTo("/matches/" + id);
        });

        // Adding a second player re-announces the team, but only the new player hears about it.
        call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, Map.of("players", List.of(
                Map.of("memberId", first[0], "role", "captain"), Map.of("memberId", second[0], "role", "player")), "publish", true));
        assertThat(about(firstPhone, id)).hasSize(1);
        assertThat(about(secondPhone, id)).hasSize(1);

        assertThat(call(HttpMethod.POST, "/api/admin/fixtures/" + id + "/cancel", admin, Map.of("reason", "Ground closed"))
                .status()).isEqualTo(200);
        assertThat(pushes(firstPhone)).anySatisfy(m -> {
            assertThat(m.title()).isEqualTo("Match cancelled: vs " + opponent);
            assertThat(m.body()).endsWith("Ground closed");
        });
    }

    @Test
    void previewsAreShortAndOnOneLine() {
        assertThat(PushService.preview("Line one\n\nline   two")).isEqualTo("Line one line two");
        assertThat(PushService.preview("x".repeat(400))).hasSize(150).endsWith("…");
    }
}
