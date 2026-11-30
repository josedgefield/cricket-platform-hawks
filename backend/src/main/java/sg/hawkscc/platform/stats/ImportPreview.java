package sg.hawkscc.platform.stats;

import java.util.List;
import java.util.Map;

/**
 * What an import would do, before anything is saved.
 *
 * @param unchanged  this exact content was imported before; importing it again changes nothing
 * @param rows       the players (or teams, for a points table) read, with their figures
 * @param newPlayers names not seen before from this source: they become new players unless
 *                   linked to an existing one first
 * @param errors     problems that would stop the import
 */
public record ImportPreview(boolean unchanged, int rowCount, List<Row> rows, List<String> newPlayers,
                            List<String> warnings, List<String> errors) {

    /** @param known the name is already linked to a player */
    public record Row(String name, boolean known, Map<String, Object> figures) {
    }
}
