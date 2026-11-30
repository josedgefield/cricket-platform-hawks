package sg.hawkscc.platform.membership;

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

/** Seasons and memberships through the real HTTP API and Postgres. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class MembershipApiIntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @Value("${local.server.port}")
    int port;

    @Value("${hawks.identity.dev-superuser.email}")
    String superEmail;

    @Value("${hawks.identity.dev-superuser.password}")
    String superPassword;

    @Autowired
    MailGateway mail;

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
        List<Map<String, Object>> list(String key) {
            return (List<Map<String, Object>>) get(key);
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

    @Test
    void adminsKeepEachMembersMembershipPerSeason() {
        String[] p = player("Season Member");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Singapore"));
        String label = "Season " + UUID.randomUUID().toString().substring(0, 6);

        assertThat(call(HttpMethod.POST, "/api/admin/seasons", p[1], Map.of("label", label)).status()).isEqualTo(403);
        assertThat(call(HttpMethod.POST, "/api/admin/seasons", admin, Map.of("label", label,
                "startsOn", today.toString(), "endsOn", today.minusDays(1).toString())).status()).isEqualTo(400);

        Result season = call(HttpMethod.POST, "/api/admin/seasons", admin, Map.of("label", label,
                "startsOn", today.minusDays(30).toString(), "endsOn", today.plusDays(300).toString()));
        assertThat(season.status()).isEqualTo(201);
        assertThat(season.get("current")).isEqualTo(true);
        String id = (String) season.get("id");

        // Seasons can't overlap.
        assertThat(call(HttpMethod.POST, "/api/admin/seasons", admin, Map.of("label", label + " B",
                "startsOn", today.toString(), "endsOn", today.plusDays(10).toString())).status()).isEqualTo(409);

        String path = "/api/admin/seasons/" + id + "/memberships/" + p[0];
        assertThat(call(HttpMethod.PUT, path, admin, Map.of("type", "lifetime", "status", "active")).status()).isEqualTo(400);
        Result set = call(HttpMethod.PUT, path, admin, Map.of("type", "student", "status", "active", "note", "NUS"));
        assertThat(set.status()).isEqualTo(200);
        assertThat(set.list("members")).anySatisfy(m -> {
            assertThat(m.get("memberId")).isEqualTo(p[0]);
            assertThat(m.get("type")).isEqualTo("student");
            assertThat(m.get("status")).isEqualTo("active");
        });

        List<Map<String, Object>> mine = http.get().uri("/api/me/memberships").headers(h -> h.setBearerAuth(p[1]))
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
        assertThat(mine).singleElement().satisfies(m -> {
            assertThat(m.get("season")).isEqualTo(label);
            assertThat(m.get("type")).isEqualTo("student");
            assertThat(m.get("current")).isEqualTo(true);
        });

        Result removed = call(HttpMethod.DELETE, path, admin, null);
        assertThat(removed.list("members")).anySatisfy(m -> {
            assertThat(m.get("memberId")).isEqualTo(p[0]);
            assertThat(m.get("type")).isNull();
        });
        assertThat(call(HttpMethod.GET, "/api/admin/seasons/" + UUID.randomUUID() + "/memberships", admin, null).status())
                .isEqualTo(404);
    }
}
