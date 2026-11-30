package sg.hawkscc.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class TotpTest {

    // RFC 6238 appendix B (SHA-1), last 6 digits.
    private static final String RFC_SECRET = Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void matchesTheRfcTestVectors() {
        assertThat(RFC_SECRET).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(Totp.code(RFC_SECRET, Totp.step(59))).isEqualTo("287082");
        assertThat(Totp.code(RFC_SECRET, Totp.step(1111111109))).isEqualTo("081804");
        assertThat(Totp.code(RFC_SECRET, Totp.step(2000000000))).isEqualTo("279037");
    }

    @Test
    void acceptsOneStepOfClockDriftAndEachCodeOnlyOnce() {
        long now = 1_000_000;
        assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, now - 1), now, null)).isEqualTo(now - 1);
        assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, now + 1), now, null)).isEqualTo(now + 1);
        assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, now - 2), now, null)).isEqualTo(-1);
        assertThat(Totp.verify(RFC_SECRET, Totp.code(RFC_SECRET, now), now, now)).isEqualTo(-1);
        assertThat(Totp.verify(RFC_SECRET, "12345", now, null)).isEqualTo(-1);
        assertThat(Totp.verify(RFC_SECRET, "123 456", now, null)).isIn(-1L, now - 1, now, now + 1);
    }

    @Test
    void secretsRoundTripThroughBase32() {
        String secret = Totp.newSecret();
        assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
        assertThat(Totp.base32(Totp.unbase32(secret))).isEqualTo(secret);
        assertThat(Totp.uri("Hawks Cricket Club", "ann@example.org", secret))
                .startsWith("otpauth://totp/Hawks%20Cricket%20Club:ann%40example.org?secret=" + secret);
    }

    @Test
    void recoveryCodesAreReadLeniently() {
        assertThat(TwoFactorCheck.normaliseRecoveryCode(" abcde-fgh23 ")).isEqualTo("ABCDEFGH23");
        assertThat(TwoFactorCheck.normaliseRecoveryCode("123456")).isNull();
    }

    @Test
    void secretsAreEncryptedAtRest() {
        var box = new SecretBox("ZGV2LW9ubHkta2V5LWRvLW5vdC11c2UtaW4tcHJvZCE=");
        String sealed = box.seal("GEZDGNBV");
        assertThat(sealed).doesNotContain("GEZDGNBV");
        assertThat(box.seal("GEZDGNBV")).isNotEqualTo(sealed);   // a fresh nonce each time
        assertThat(box.open(sealed)).isEqualTo("GEZDGNBV");
    }
}
