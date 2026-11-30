package sg.hawkscc.platform.matches;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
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

/** Fixtures, availability, results and team selection through the real HTTP API and Postgres. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class FixtureApiIntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final ZoneId SGT = ZoneId.of("Asia/Singapore");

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
        Map<String, Object> fixture() {
            return (Map<String, Object>) get("fixture");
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
                    // a list or an empty body
                }
            }
            return new Result(res.getStatusCode().value(), parsed);
        });
    }

    private List<Map<String, Object>> list(String path, String token) {
        return http.get().uri(path).headers(h -> h.setBearerAuth(token)).retrieve()
                .body(new ParameterizedTypeReference<>() {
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

    private Result fixture(String opponent, LocalDate date, String time) {
        return call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("competition", "SCA Division 3",
                "opponent", opponent, "venue", "Kallang Cricket Field", "venueNotes", "Report 45 min early",
                "date", date.toString(), "time", time, "homeAway", "home"));
    }

    private static LocalDate today() {
        return LocalDate.now(SGT);
    }

    @Test
    void membersSeeUpcomingFixturesAndAnswerForThemselves() {
        String[] p = player("Keen Player");
        String opponent = "Lions " + UUID.randomUUID();
        Result created = fixture(opponent, today().plusDays(5), "09:30");
        assertThat(created.status()).isEqualTo(201);
        String id = (String) created.fixture().get("id");
        assertThat(created.fixture().get("date")).isEqualTo(today().plusDays(5).toString());
        assertThat(created.fixture().get("time")).isEqualTo("09:30");
        assertThat(created.fixture().get("open")).isEqualTo(true);

        assertThat(list("/api/fixtures", p[1])).extracting(f -> f.get("opponent")).contains(opponent);

        Result answered = call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1],
                Map.of("status", "maybe", "note", "Can only bat"));
        assertThat(answered.status()).isEqualTo(200);
        @SuppressWarnings("unchecked")
        Map<String, Object> mine = (Map<String, Object>) answered.fixture().get("myAvailability");
        assertThat(mine).containsEntry("status", "maybe").containsEntry("note", "Can only bat");
        // Changing your mind replaces the answer.
        answered = call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1], Map.of("status", "yes"));
        @SuppressWarnings("unchecked")
        Map<String, Object> counts = (Map<String, Object>) answered.fixture().get("counts");
        assertThat(((Number) counts.get("yes")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(answered.list("squad")).filteredOn(s -> p[0].equals(s.get("memberId")))
                .singleElement().satisfies(s -> assertThat(s.get("status")).isEqualTo("yes"));

        assertThat(call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1], Map.of("status", "perhaps")).status())
                .isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures", p[1], Map.of("competition", "x", "opponent", "y",
                "date", today().toString(), "time", "10:00")).status()).isEqualTo(403);
        assertThat(call(HttpMethod.GET, "/api/fixtures", null, null).status()).isEqualTo(401);
    }

    @Test
    void notesAreOnlyVisibleToAdminsAndTheMemberThemselves() {
        String[] writer = player("Note Writer");
        String[] reader = player("Note Reader");
        String id = (String) fixture("Tigers " + UUID.randomUUID(), today().plusDays(3), "14:00").fixture().get("id");
        call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", writer[1], Map.of("status", "no", "note", "Family wedding"));

        Result asReader = call(HttpMethod.GET, "/api/fixtures/" + id, reader[1], null);
        assertThat(asReader.list("squad")).filteredOn(s -> writer[0].equals(s.get("memberId")))
                .singleElement().satisfies(s -> {
                    assertThat(s.get("status")).isEqualTo("no");
                    assertThat(s.get("note")).isNull();
                });
        Result asAdmin = call(HttpMethod.GET, "/api/fixtures/" + id, admin, null);
        assertThat(asAdmin.list("squad")).filteredOn(s -> writer[0].equals(s.get("memberId")))
                .singleElement().satisfies(s -> assertThat(s.get("note")).isEqualTo("Family wedding"));
    }

    @Test
    void availabilityClosesWhenTheMatchStartsAndResultsMoveItToPast() {
        String[] p = player("Late Player");
        String opponent = "Hornets " + UUID.randomUUID();
        String id = (String) fixture(opponent, today().minusDays(2), "09:00").fixture().get("id");

        Result late = call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1], Map.of("status", "yes"));
        assertThat(late.status()).isEqualTo(409);
        assertThat(list("/api/fixtures", p[1])).extracting(f -> f.get("opponent")).doesNotContain(opponent);
        assertThat(list("/api/fixtures/past", p[1])).extracting(f -> f.get("opponent")).contains(opponent);

        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/result", admin, Map.of("outcome", "victory")).status())
                .isEqualTo(400);
        Result result = call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/result", admin, Map.of("outcome", "won",
                "hawksScore", "182/6 (20)", "opponentScore", "150 all out (18.3)", "note", "Shreyas 4/22"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.fixture().get("status")).isEqualTo("completed");
        assertThat(result.fixture().get("outcome")).isEqualTo("won");
        assertThat(result.fixture().get("hawksScore")).isEqualTo("182/6 (20)");

        // A played match can't then be cancelled.
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures/" + id + "/cancel", admin, Map.of("reason", "Rain")).status())
                .isEqualTo(409);
    }

    @Test
    void cancellingAFixtureClosesAvailability() {
        String[] p = player("Rained Off");
        String id = (String) fixture("Eagles " + UUID.randomUUID(), today().plusDays(7), "10:00").fixture().get("id");
        Result cancelled = call(HttpMethod.POST, "/api/admin/fixtures/" + id + "/cancel", admin, Map.of("reason", "Ground closed"));
        assertThat(cancelled.fixture().get("status")).isEqualTo("cancelled");
        assertThat(cancelled.fixture().get("cancelReason")).isEqualTo("Ground closed");
        assertThat(call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1], Map.of("status", "yes")).status())
                .isEqualTo(409);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/result", admin, Map.of("outcome", "won")).status())
                .isEqualTo(409);
    }

    @Test
    void theTeamIsADraftUntilAnnounced() {
        String[] captain = player("Team Captain");
        String[] keeper = player("Team Keeper");
        String[] left = player("Left Out");
        String id = (String) fixture("Falcons " + UUID.randomUUID(), today().plusDays(4), "13:00").fixture().get("id");

        Map<String, Object> draft = new HashMap<>();
        draft.put("players", List.of(Map.of("memberId", captain[0], "role", "captain"),
                Map.of("memberId", keeper[0], "role", "wicketkeeper")));
        draft.put("publish", false);
        Result saved = call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, draft);
        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.list("selection")).hasSize(2);
        assertThat(saved.fixture().get("selectionPublished")).isEqualTo(false);

        // Players don't see a draft.
        Result before = call(HttpMethod.GET, "/api/fixtures/" + id, captain[1], null);
        assertThat(before.list("selection")).isEmpty();
        assertThat(before.fixture().get("mySelection")).isNull();

        draft.put("publish", true);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, draft).status()).isEqualTo(200);
        Result after = call(HttpMethod.GET, "/api/fixtures/" + id, captain[1], null);
        assertThat(after.list("selection")).extracting(s -> s.get("role")).containsExactly("captain", "wicketkeeper");
        assertThat(after.fixture().get("mySelection")).isEqualTo("captain");
        assertThat(call(HttpMethod.GET, "/api/fixtures/" + id, left[1], null).fixture().get("mySelection")).isNull();

        // Invalid teams are refused.
        Map<String, Object> twoCaptains = Map.of("players", List.of(Map.of("memberId", captain[0], "role", "captain"),
                Map.of("memberId", keeper[0], "role", "captain")), "publish", true);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, twoCaptains).status()).isEqualTo(400);
        Map<String, Object> twice = Map.of("players", List.of(Map.of("memberId", captain[0], "role", "player"),
                Map.of("memberId", captain[0], "role", "twelfth")), "publish", false);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, twice).status()).isEqualTo(400);
        Map<String, Object> stranger = Map.of("players", List.of(Map.of("memberId", UUID.randomUUID().toString(), "role", "player")),
                "publish", false);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, stranger).status()).isEqualTo(400);
        assertThat(call(HttpMethod.PUT, "/api/admin/fixtures/" + id + "/selection", admin, Map.of("players", List.of(), "publish", true))
                .status()).isEqualTo(400);
    }

    @Test
    void invalidFixturesAreRefused() {
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("competition", "SCA", "opponent", "X",
                "date", "2026-02-30", "time", "10:00")).status()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("competition", "SCA", "opponent", "X",
                "date", today().toString(), "time", "10:00", "homeAway", "abroad")).status()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("competition", "SCA", "opponent", "X",
                "date", today().toString(), "time", "10:00", "mapUrl", "javascript:alert(1)")).status()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/admin/fixtures", admin, Map.of("opponent", "X",
                "date", today().toString(), "time", "10:00")).status()).isEqualTo(400);
        assertThat(call(HttpMethod.GET, "/api/fixtures/" + UUID.randomUUID(), admin, null).status()).isEqualTo(404);
    }

    @Test
    void membersGetAPrivateCalendarLinkWithTheClubsFixtures() {
        String[] p = player("Calendar User");
        String opponent = "Calendar Rivals " + UUID.randomUUID().toString().substring(0, 6);
        String id = (String) fixture(opponent, today().plusDays(6), "09:30").fixture().get("id");
        call(HttpMethod.PUT, "/api/fixtures/" + id + "/availability", p[1], Map.of("status", "yes"));

        assertThat(call(HttpMethod.GET, "/api/me/calendar", null, null).status()).isEqualTo(401);
        assertThat(call(HttpMethod.GET, "/api/me/calendar", p[1], null).get("active")).isEqualTo(false);
        Result created = call(HttpMethod.POST, "/api/me/calendar", p[1], null);
        String url = (String) created.get("url");
        assertThat(url).startsWith("http://localhost:8081/api/calendar/").endsWith(".ics");
        String path = url.substring("http://localhost:8081".length());

        // Calendar apps fetch it without signing in.
        String raw = http.get().uri(path).retrieve().body(String.class);
        assertThat(raw).startsWith("BEGIN:VCALENDAR\r\n").contains("END:VCALENDAR");
        String ics = raw.replace("\r\n ", ""); // unfold long lines
        assertThat(ics).contains("SUMMARY:Hawks CC vs " + opponent).contains("UID:" + id + "@hawkscc")
                .contains("Your availability: yes").contains("LOCATION:Kallang Cricket Field");
        assertThat(ics).contains("DTSTART:" + today().plusDays(6).toString().replace("-", "") + "T013000Z");

        // A new link turns the old one off; turning it off stops it too.
        String second = (String) call(HttpMethod.POST, "/api/me/calendar", p[1], null).get("url");
        assertThat(call(HttpMethod.GET, path, null, null).status()).isEqualTo(404);
        assertThat(call(HttpMethod.GET, second.substring("http://localhost:8081".length()), null, null).status()).isEqualTo(200);
        assertThat(call(HttpMethod.DELETE, "/api/me/calendar", p[1], null).status()).isEqualTo(204);
        assertThat(call(HttpMethod.GET, second.substring("http://localhost:8081".length()), null, null).status()).isEqualTo(404);
        assertThat(call(HttpMethod.GET, "/api/calendar/made-up-token.ics", null, null).status()).isEqualTo(404);
    }
}
