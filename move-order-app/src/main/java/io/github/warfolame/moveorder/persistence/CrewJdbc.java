package io.github.warfolame.moveorder.persistence;

import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewBusy;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.DuplicateCrew;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The {@code crew} and {@code crew_booking} tables (Flyway {@code V3}). A booking is the crew and
 * the day of one order; the database, not this class, makes sure a crew has one move a day.
 */
@Repository
public class CrewJdbc {

    /** The name of the UNIQUE (crew_id, move_date) constraint in V3__crews.sql. */
    static final String ONE_MOVE_PER_DAY = "crew_booking_one_move_per_day";

    private static final String COLUMNS = "id, name, size, truck, active";

    private final JdbcTemplate jdbc;

    public CrewJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @throws DuplicateCrew if a crew with this name exists */
    public void insert(Crew crew) {
        try {
            jdbc.update("INSERT INTO crew (id, name, size, truck, active) VALUES (?, ?, ?, ?, ?)",
                    crew.id().value(), crew.name(), crew.size(), crew.truck(), crew.active());
        } catch (DuplicateKeyException e) {
            throw new DuplicateCrew(crew.name(), e);
        }
    }

    public List<Crew> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM crew ORDER BY name", CrewJdbc::toCrew);
    }

    public Optional<Crew> findById(CrewId id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM crew WHERE id = ?", CrewJdbc::toCrew, id.value())
                .stream().findFirst();
    }

    public void updateActive(Crew crew) {
        jdbc.update("UPDATE crew SET active = ? WHERE id = ?", crew.active(), crew.id().value());
    }

    /**
     * Books the crew for the order's move day.
     *
     * @throws CrewBusy if the crew already has a move that day (the UNIQUE constraint said so)
     */
    public void book(MoveOrderId order, Crew crew, LocalDate day) {
        try {
            jdbc.update("INSERT INTO crew_booking (move_order_id, crew_id, move_date) VALUES (?, ?, ?)",
                    order.value(), crew.id().value(), day);
        } catch (DuplicateKeyException e) {
            if (String.valueOf(e.getMessage()).contains(ONE_MOVE_PER_DAY)) {
                throw new CrewBusy(crew.name(), day, e);
            }
            throw new IllegalStateException("order " + order.value() + " is already booked", e);
        }
    }

    /** Frees the crew's day (a cancel). Nothing happens if the order had no booking. */
    public void release(MoveOrderId order) {
        jdbc.update("DELETE FROM crew_booking WHERE move_order_id = ?", order.value());
    }

    /** The crews that already have a move on this day. */
    public Set<CrewId> busyOn(LocalDate day) {
        return new HashSet<>(jdbc.query("SELECT crew_id FROM crew_booking WHERE move_date = ?",
                (rs, n) -> new CrewId(rs.getObject("crew_id", UUID.class)), day));
    }

    private static Crew toCrew(ResultSet rs, int rowNum) throws SQLException {
        return new Crew(
                new CrewId(rs.getObject("id", UUID.class)),
                rs.getString("name"),
                rs.getInt("size"),
                rs.getString("truck"),
                rs.getBoolean("active"));
    }
}
