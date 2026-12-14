package io.github.warfolame.moveorder;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway owns the schema: the context migrates the database to the latest version when it starts.
 * A test only deletes the rows it wrote, so every test starts from no rows, never from no table:
 * nothing here drops or truncates a table.
 */
public final class TestDatabase {

    /** Every table of the app, children before the rows they point to. Not {@code flyway_schema_history}. */
    private static final List<String> TABLES = List.of("move_order_event", "crew_booking", "move_order", "crew", "app_user");

    private TestDatabase() {
    }

    public static void clean(JdbcTemplate jdbc) {
        for (String table : TABLES) {
            jdbc.update("DELETE FROM " + table);
        }
    }
}
