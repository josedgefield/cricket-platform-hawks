package sg.hawkscc.platform.stats.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;

class CorrectionsTest {

    private static final StatLine IMPORTED = new StatLine(10,
            new StatLine.Batting(9, 1, 225, 174, 61, 20, 5),
            new StatLine.Bowling(5, 60, 0, 70, 3),
            new StatLine.Fielding(4, null, 1, 5),
            new StatLine.Reported(new BigDecimal("28.13"), new BigDecimal("129.31"), new BigDecimal("7.00"), null));

    @Test
    void aCorrectedCountReplacesTheImportedOneAndDropsThatCategorysPrintedRates() {
        StatLine fixed = Corrections.apply(IMPORTED, Map.of("bat_runs", 230));
        assertThat(fixed.batting().runs()).isEqualTo(230);
        assertThat(fixed.batting().balls()).isEqualTo(174);
        assertThat(fixed.reported().battingAverage()).isNull();
        assertThat(fixed.reported().strikeRate()).isNull();
        // Bowling wasn't touched, so its printed rate still stands.
        assertThat(fixed.reported().economy()).isEqualByComparingTo("7.00");
        assertThat(fixed.bowling()).isEqualTo(IMPORTED.bowling());
    }

    @Test
    void anUnknownFigureCanBeFilledIn() {
        StatLine fixed = Corrections.apply(IMPORTED, Map.of("field_stumpings", 2, "matches", 11));
        assertThat(fixed.fielding().stumpings()).isEqualTo(2);
        assertThat(fixed.matches()).isEqualTo(11);
        assertThat(fixed.reported()).isEqualTo(IMPORTED.reported());
    }

    @Test
    void noCorrectionsLeavesTheLineAlone() {
        assertThat(Corrections.apply(IMPORTED, Map.of())).isSameAs(IMPORTED);
    }

    @Test
    void columnsAreNamedAsTheApiNamesThem() {
        assertThat(Corrections.apiField("bat_not_outs")).isEqualTo("batting.notOuts");
        assertThat(Corrections.apiField("bowl_balls")).isEqualTo("bowling.balls");
        assertThat(Corrections.apiField("field_run_outs")).isEqualTo("fielding.runOuts");
        assertThat(Corrections.apiField("matches")).isEqualTo("matches");
        assertThat(Corrections.FIELDS).allSatisfy(f -> assertThat(f).doesNotStartWith("reported"));
    }
}
