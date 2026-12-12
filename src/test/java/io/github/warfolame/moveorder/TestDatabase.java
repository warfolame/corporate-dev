package io.github.warfolame.moveorder;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway owns the schema: the context migrates the database to the latest version when it starts.
 * A test only empties the tables it wrote to, so every test starts from no rows, never from no table.
 */
public final class TestDatabase {

    /** Every table of the app, children first. {@code flyway_schema_history} is not one of them. */
    private static final String TABLES = "move_order_event, crew_booking, move_order, crew, app_user";

    private TestDatabase() {
    }

    public static void clean(JdbcTemplate jdbc) {
        jdbc.execute("TRUNCATE " + TABLES + " RESTART IDENTITY CASCADE");
    }
}
