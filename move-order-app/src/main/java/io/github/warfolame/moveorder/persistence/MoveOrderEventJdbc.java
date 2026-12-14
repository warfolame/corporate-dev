package io.github.warfolame.moveorder.persistence;

import io.github.warfolame.moveorder.domain.EventType;
import io.github.warfolame.moveorder.domain.MoveOrderEvent;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The {@code move_order_event} table (Flyway {@code V4}): the history of every order. Rows are only
 * added, in the same transaction as the change they describe.
 */
@Repository
public class MoveOrderEventJdbc {

    private final JdbcTemplate jdbc;

    public MoveOrderEventJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void append(MoveOrderEvent event) {
        jdbc.update("""
                        INSERT INTO move_order_event (move_order_id, type, status, actor, note, correlation_id)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """,
                event.orderId().value(),
                event.type().name(),
                MoveOrderJdbc.toColumn(event.status()),
                event.actor(),
                event.note(),
                event.correlationId());
    }

    /** Oldest first. */
    public List<MoveOrderEvent> history(MoveOrderId order) {
        return jdbc.query("""
                        SELECT type, status, actor, note, correlation_id, at
                        FROM move_order_event WHERE move_order_id = ? ORDER BY id
                        """,
                (rs, n) -> new MoveOrderEvent(
                        order,
                        EventType.valueOf(rs.getString("type")),
                        MoveOrderJdbc.toStatus(rs.getString("status")),
                        rs.getString("actor"),
                        rs.getString("note"),
                        rs.getString("correlation_id"),
                        rs.getObject("at", OffsetDateTime.class).toInstant()),
                order.value());
    }
}
