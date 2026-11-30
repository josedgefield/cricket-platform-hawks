package sg.hawkscc.platform.matches;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class CalendarFormatTest {

    @Test
    void textIsEscapedForICalendar() {
        assertThat(CalendarService.escape("Kallang, Field 2; bring \\ kit\nReport early"))
                .isEqualTo("Kallang\\, Field 2\\; bring \\\\ kit\\nReport early");
    }

    @Test
    void longLinesAreFoldedAt75BytesWithoutSplittingCharacters() {
        StringBuilder out = new StringBuilder();
        CalendarService.line(out, "DESCRIPTION:" + "é".repeat(100));
        String[] lines = out.toString().split("\r\n");
        assertThat(lines.length).isGreaterThan(1);
        for (String l : lines) {
            assertThat(l.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75);
        }
        assertThat(String.join("", out.toString().split("\r\n ")).trim()).isEqualTo("DESCRIPTION:" + "é".repeat(100));
    }
}
