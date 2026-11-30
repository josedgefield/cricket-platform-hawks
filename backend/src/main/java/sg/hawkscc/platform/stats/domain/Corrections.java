package sg.hawkscc.platform.stats.domain;

import java.util.List;
import java.util.Map;

/**
 * Applies a stats admin's corrections to one imported line (one player, competition and source).
 * A corrected count replaces the imported one. The source's printed rates for that category no
 * longer match the corrected counts, so they're dropped and the rates are recalculated.
 */
public final class Corrections {

    /** The correctable columns, as stored (and as V13__stat_corrections.sql allows). */
    public static final List<String> FIELDS = List.of(
            "matches", "bat_inns", "bat_not_outs", "bat_runs", "bat_balls", "bat_high_score", "bat_fours", "bat_sixes",
            "bowl_inns", "bowl_balls", "bowl_maidens", "bowl_runs", "bowl_wickets",
            "field_catches", "field_stumpings", "field_run_outs", "field_dismissals");

    private Corrections() {
    }

    public static StatLine apply(StatLine line, Map<String, Integer> fixes) {
        if (fixes == null || fixes.isEmpty()) {
            return line;
        }
        StatLine.Batting b = line.batting();
        StatLine.Bowling w = line.bowling();
        StatLine.Fielding f = line.fielding();
        StatLine.Batting nb = new StatLine.Batting(
                fix(fixes, "bat_inns", b.inns()), fix(fixes, "bat_not_outs", b.notOuts()), fix(fixes, "bat_runs", b.runs()),
                fix(fixes, "bat_balls", b.balls()), fix(fixes, "bat_high_score", b.highScore()),
                fix(fixes, "bat_fours", b.fours()), fix(fixes, "bat_sixes", b.sixes()));
        StatLine.Bowling nw = new StatLine.Bowling(
                fix(fixes, "bowl_inns", w.inns()), fix(fixes, "bowl_balls", w.balls()),
                fix(fixes, "bowl_maidens", w.maidens()), fix(fixes, "bowl_runs", w.runs()),
                fix(fixes, "bowl_wickets", w.wickets()));
        StatLine.Fielding nf = new StatLine.Fielding(
                fix(fixes, "field_catches", f.catches()), fix(fixes, "field_stumpings", f.stumpings()),
                fix(fixes, "field_run_outs", f.runOuts()), fix(fixes, "field_dismissals", f.dismissals()));
        StatLine.Reported r = line.reported();
        boolean battingFixed = fixes.keySet().stream().anyMatch(k -> k.startsWith("bat_"));
        boolean bowlingFixed = fixes.keySet().stream().anyMatch(k -> k.startsWith("bowl_"));
        StatLine.Reported nr = new StatLine.Reported(
                battingFixed ? null : r.battingAverage(), battingFixed ? null : r.strikeRate(),
                bowlingFixed ? null : r.economy(), bowlingFixed ? null : r.bowlingAverage());
        return new StatLine(fix(fixes, "matches", line.matches()), nb, nw, nf, nr);
    }

    private static Integer fix(Map<String, Integer> fixes, String field, Integer imported) {
        return fixes.containsKey(field) ? fixes.get(field) : imported;
    }

    /** "bat_not_outs" → "batting.notOuts", as the API names figures. */
    public static String apiField(String column) {
        String prefix;
        String rest;
        if (column.startsWith("bat_")) {
            prefix = "batting.";
            rest = column.substring(4);
        } else if (column.startsWith("bowl_")) {
            prefix = "bowling.";
            rest = column.substring(5);
        } else if (column.startsWith("field_")) {
            prefix = "fielding.";
            rest = column.substring(6);
        } else {
            return column;
        }
        StringBuilder out = new StringBuilder(prefix);
        boolean up = false;
        for (char c : rest.toCharArray()) {
            if (c == '_') {
                up = true;
            } else {
                out.append(up ? Character.toUpperCase(c) : c);
                up = false;
            }
        }
        return out.toString();
    }
}
