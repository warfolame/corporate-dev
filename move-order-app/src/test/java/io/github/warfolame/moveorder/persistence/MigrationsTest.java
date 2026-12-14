package io.github.warfolame.moveorder.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.warfolame.moveorder.TestDatabase;
import io.github.warfolame.moveorder.config.Application;
import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.persistence.MoveOrderEntity;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flyway owns the schema. The context started, so every migration ran on this database; here we read
 * what Flyway wrote down and check that the rules live in the database, not only in Java.
 */
@SpringBootTest(classes = Application.class)
class MigrationsTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MoveOrderRepository rows;

    @Autowired
    private CrewJdbc crews;

    @BeforeEach
    void cleanDatabase() {
        TestDatabase.clean(jdbc);
    }

    @Test
    void everyMigrationRanOnceAndSucceeded() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IS NOT NULL AND success ORDER BY installed_rank",
                String.class);

        assertEquals(List.of("1", "2", "3", "4", "5"), versions, "a fresh database runs V1; a Lab 5 database is baselined at 1");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE NOT success", Integer.class));
    }

    @Test
    void theDatabaseRefusesACancelWithoutAReason() {
        MoveOrder order = MoveOrder.requested(MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0042"), "Office");
        rows.saveAndFlush(MoveOrderEntity.of(order));

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE move_order SET status = 'CANCELLED' WHERE id = ?", order.id().value()));
    }

    @Test
    void theDatabaseRefusesAnUnknownStatusAndAWrongCrewSize() {
        MoveOrder order = MoveOrder.requested(MoveOrderId.newId(), new MoveOrderNumber("MO-2026-0042"), "Office");
        rows.saveAndFlush(MoveOrderEntity.of(order));

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE move_order SET status = 'ARCHIVED' WHERE id = ?", order.id().value()));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO crew (id, name, size, truck) VALUES (gen_random_uuid(), 'Solo', 1, 'Bike')"));
    }

    /** The dev seed runs on every start: a crew that took a demo name must not stop the app. */
    @Test
    void theDevSeedRunsAgainOverACrewThatTookADemoName() throws IOException {
        Crew impostor = new Crew(CrewId.newId(), "Alatau", 4, "Hyundai Porter, 3 m", true);
        crews.insert(impostor);
        String seed = Files.readString(Path.of("src/main/resources/db/dev/afterMigrate.sql"));

        jdbc.execute(seed);
        jdbc.execute(seed);

        assertEquals("Alatau", crews.findById(new CrewId(UUID.fromString(
                "c4e00001-2026-4000-8000-000000000001"))).orElseThrow().name());
        assertEquals("Alatau #" + impostor.id().value().toString().substring(0, 8),
                crews.findById(impostor.id()).orElseThrow().name());
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM move_order", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM crew_booking", Integer.class));
    }
}
