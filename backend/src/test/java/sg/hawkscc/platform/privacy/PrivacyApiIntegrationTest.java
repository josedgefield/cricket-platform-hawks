package sg.hawkscc.platform.privacy;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import sg.hawkscc.platform.SignIn;
import sg.hawkscc.platform.TestcontainersConfiguration;
import sg.hawkscc.platform.identity.MailGateway;
import sg.hawkscc.platform.identity.OutboxMailGateway;

/** Download my data, erasure requests, and what erasing does, through the real HTTP API and Postgres. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class PrivacyApiIntegrationTest {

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
    JdbcClient jdbc;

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
    void membersDownloadTheirOwnData() {
        String[] p = player("Data Owner");
        assertThat(call(HttpMethod.GET, "/api/me/data", null, null).status()).isEqualTo(401);
        call(HttpMethod.POST, "/api/feedback", p[1], Map.of("category", "app", "body", "Signed feedback", "anonymous", false));
        call(HttpMethod.POST, "/api/feedback", p[1], Map.of("category", "app", "body", "Anonymous feedback", "anonymous", true));

        Result data = call(HttpMethod.GET, "/api/me/data", p[1], null);
        assertThat(data.status()).isEqualTo(200);
        @SuppressWarnings("unchecked")
        Map<String, Object> profile = (Map<String, Object>) data.get("profile");
        assertThat(profile.get("displayName")).isEqualTo("Data Owner");
        assertThat(data.list("feedback")).singleElement().satisfies(f -> assertThat(f.get("body")).isEqualTo("Signed feedback"));
        assertThat(data.get("finance")).isNotNull();
        assertThat(data.list("availability")).isEmpty();
        assertThat(data.get("exportedAt")).isNotNull();
    }

    @Test
    void anErasureRequestIsHandledBySupportAndErasesPersonalDetails() {
        String[] p = player("Leaving Member");
        String feed = ((String) call(HttpMethod.POST, "/api/me/calendar", p[1], null).get("url"))
                .substring("http://localhost:8081".length());
        assertThat(call(HttpMethod.GET, feed, null, null).status()).isEqualTo(200);
        assertThat(call(HttpMethod.POST, "/api/me/devices", p[1], Map.of("token",
                "ExponentPushToken[erase" + UUID.randomUUID().toString().replace("-", "") + "]", "platform", "ios")).status())
                .isEqualTo(204);
        Result asked = call(HttpMethod.POST, "/api/me/privacy-requests", p[1], Map.of("reason", "Moving overseas"));
        assertThat(asked.status()).isEqualTo(201);
        String id = (String) asked.get("id");
        assertThat(asked.get("status")).isEqualTo("open");
        assertThat(call(HttpMethod.POST, "/api/me/privacy-requests", p[1], null).status()).isEqualTo(409);

        // Members can't see the queue; support can.
        assertThat(call(HttpMethod.GET, "/api/admin/privacy-requests", p[1], null).status()).isEqualTo(403);
        List<Map<String, Object>> open = http.get().uri("/api/admin/privacy-requests?status=open")
                .headers(h -> h.setBearerAuth(admin)).retrieve().body(new ParameterizedTypeReference<>() {
                });
        assertThat(open).anySatisfy(r -> assertThat(r.get("id")).isEqualTo(id));

        Result done = call(HttpMethod.POST, "/api/admin/privacy-requests/" + id + "/complete", admin, Map.of("note", "Fees settled"));
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.get("status")).isEqualTo("completed");
        assertThat(done.get("memberName")).isEqualTo("Former member");
        assertThat(call(HttpMethod.POST, "/api/admin/privacy-requests/" + id + "/complete", admin, null).status()).isEqualTo(409);

        // Signed out everywhere, and the row is anonymised but kept.
        assertThat(call(HttpMethod.GET, "/api/me", p[1], null).status()).isEqualTo(401);
        Result member = call(HttpMethod.GET, "/api/admin/members/" + p[0], admin, null);
        assertThat(member.get("displayName")).isEqualTo("Former member");
        assertThat(member.get("status")).isEqualTo("deactivated");
        assertThat((String) member.get("email")).endsWith("@erased.invalid");
        assertThat(member.get("phone")).isNull();
        assertThat(call(HttpMethod.GET, feed, null, null).status()).isEqualTo(404);
        assertThat(jdbc.sql("select count(*) from push_devices where member_id = cast(:m as uuid)").param("m", p[0])
                .query(Integer.class).single()).isZero();
    }

    @Test
    void decliningNeedsAReason() {
        String[] p = player("Owes Fees");
        String id = (String) call(HttpMethod.POST, "/api/me/privacy-requests", p[1], null).get("id");
        assertThat(call(HttpMethod.POST, "/api/admin/privacy-requests/" + id + "/decline", admin, null).status()).isEqualTo(400);
        Result declined = call(HttpMethod.POST, "/api/admin/privacy-requests/" + id + "/decline", admin,
                Map.of("note", "Outstanding fees: the treasurer will contact you first"));
        assertThat(declined.get("status")).isEqualTo("declined");
        // They can ask again later.
        assertThat(call(HttpMethod.POST, "/api/me/privacy-requests", p[1], null).status()).isEqualTo(201);
        assertThat(call(HttpMethod.GET, "/api/me", p[1], null).status()).isEqualTo(200);
    }

    @Test
    void columnNamesBecomeCamelCase() {
        assertThat(PrivacyRepository.camel("starts_at")).isEqualTo("startsAt");
        assertThat(PrivacyRepository.camel("notice")).isEqualTo("notice");
    }
}
