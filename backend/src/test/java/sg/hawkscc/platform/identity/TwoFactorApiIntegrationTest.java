package sg.hawkscc.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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

/**
 * Two-step sign-in, with the server's production setting: admins need it for admin features.
 * Uses its own database (the setting differs from the other tests' context).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "hawks.identity.require-two-factor-for-admins=true")
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class TwoFactorApiIntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final String PASSWORD = "long enough phrase 42";

    @Value("${local.server.port}")
    int port;

    @Value("${hawks.identity.dev-superuser.email}")
    String superEmail;

    @Value("${hawks.identity.dev-superuser.password}")
    String superPassword;

    @Autowired
    MailGateway mail;

    RestClient http;

    @BeforeEach
    void setUp() {
        http = RestClient.create("http://localhost:" + port);
    }

    record Result(int status, Map<String, Object> body) {
        Object get(String key) {
            return body == null ? null : body.get(key);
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
                    // empty body
                }
            }
            return new Result(res.getStatusCode().value(), parsed);
        });
    }

    private static long now() {
        return Totp.step(Instant.now().getEpochSecond());
    }

    /** Signs in with the password; a member with 2FA gets a ticket instead of a token. */
    private Result signIn(String email, String password) {
        return call(HttpMethod.POST, "/api/auth/sign-in", null, Map.of("email", email, "password", password));
    }

    /** Turns 2FA on for the session's member; fills {secret, first code}; returns the recovery codes. */
    @SuppressWarnings("unchecked")
    private List<String> enable(String token, String[] secretOut) {
        Result setup = call(HttpMethod.POST, "/api/me/two-factor/setup", token, null);
        assertThat(setup.status()).isEqualTo(200);
        String secret = ((String) setup.get("secret")).replace(" ", "");
        assertThat((String) setup.get("uri")).startsWith("otpauth://totp/").contains("secret=" + secret);
        assertThat(call(HttpMethod.POST, "/api/me/two-factor/enable", token, Map.of("code", "000000")).status())
                .isEqualTo(400);
        String firstCode = Totp.code(secret, now());
        Result enabled = call(HttpMethod.POST, "/api/me/two-factor/enable", token, Map.of("code", firstCode));
        assertThat(enabled.status()).isEqualTo(200);
        secretOut[0] = secret;
        secretOut[1] = firstCode;
        return (List<String>) enabled.get("codes");
    }

    @Test
    void adminsMustTurnOnTwoStepSignInBeforeUsingAdminFeatures() {
        String token = SignIn.token(http, superEmail, superPassword);
        Result status = call(HttpMethod.GET, "/api/me/two-factor", token, null);
        assertThat(status.get("required")).isEqualTo(true);
        assertThat(status.get("adminLocked")).isEqualTo(true);
        // Locked: admin features are refused, member features still work.
        assertThat(call(HttpMethod.GET, "/api/admin/members", token, null).status()).isEqualTo(403);
        assertThat(call(HttpMethod.GET, "/api/me/statement", token, null).status()).isEqualTo(200);

        String[] secret = new String[2];
        List<String> codes = enable(token, secret);
        assertThat(codes).hasSize(8).allMatch(c -> c.matches("[A-Z2-7]{5}-[A-Z2-7]{5}"));

        // The device that turned it on is fully signed in now.
        assertThat(call(HttpMethod.GET, "/api/admin/members", token, null).status()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/me/two-factor", token, null).get("adminLocked")).isEqualTo(false);
        // Admins can't turn it off.
        assertThat(call(HttpMethod.POST, "/api/me/two-factor/disable", token, Map.of("code", codes.get(0))).status())
                .isEqualTo(403);

        // Next sign-in needs a code: a ticket, then the code.
        Result first = signIn(superEmail, superPassword);
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.get("token")).isNull();
        String ticket = (String) first.get("twoFactorTicket");
        assertThat(ticket).isNotBlank();
        assertThat(call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null, Map.of("ticket", ticket, "code", "000000")).status())
                .isEqualTo(401);
        // The code used to turn it on can't be used again; the next one can.
        assertThat(call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null,
                Map.of("ticket", ticket, "code", secret[1])).status()).isEqualTo(401);
        Result second = call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null,
                Map.of("ticket", ticket, "code", Totp.code(secret[0], now() + 1)));
        assertThat(second.status()).isEqualTo(200);
        String verified = (String) second.get("token");
        assertThat(call(HttpMethod.GET, "/api/admin/members", verified, null).status()).isEqualTo(200);
        // A ticket works once.
        assertThat(call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null,
                Map.of("ticket", ticket, "code", codes.get(1))).status()).isEqualTo(401);

        // A recovery code works once, in place of the app.
        String again = (String) signIn(superEmail, superPassword).get("twoFactorTicket");
        assertThat(call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null,
                Map.of("ticket", again, "code", codes.get(0).toLowerCase())).status()).isEqualTo(200);
        String third = (String) signIn(superEmail, superPassword).get("twoFactorTicket");
        assertThat(call(HttpMethod.POST, "/api/auth/sign-in/two-factor", null,
                Map.of("ticket", third, "code", codes.get(0))).status()).isEqualTo(401);
        assertThat(((Number) call(HttpMethod.GET, "/api/me/two-factor", verified, null).get("recoveryCodesLeft")).intValue())
                .isEqualTo(7);

        // Players may turn it on and off; a superuser can reset someone who lost their phone.
        String email = "phone-" + UUID.randomUUID().toString().substring(0, 8) + "@example.org";
        Result invited = call(HttpMethod.POST, "/api/admin/members", verified, Map.of("email", email, "displayName", "Phone Loser"));
        assertThat(invited.status()).isEqualTo(201);
        Matcher m = TOKEN.matcher(((OutboxMailGateway) mail).sentTo(email).getLast().text());
        assertThat(m.find()).isTrue();
        String player = (String) call(HttpMethod.POST, "/api/auth/invitations/" + m.group(1) + "/accept", null,
                Map.of("password", PASSWORD)).get("token");
        assertThat(call(HttpMethod.GET, "/api/me/two-factor", player, null).get("required")).isEqualTo(false);
        String[] playerSecret = new String[2];
        enable(player, playerSecret);
        assertThat(signIn(email, PASSWORD).get("twoFactorTicket")).isNotNull();

        assertThat(call(HttpMethod.POST, "/api/admin/members/" + invited.get("id") + "/reset-two-factor", verified, null).status())
                .isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/me", player, null).status()).isEqualTo(401);   // signed out everywhere
        assertThat(signIn(email, PASSWORD).get("token")).isNotNull();                        // no code needed now
    }
}
