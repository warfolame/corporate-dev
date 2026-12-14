package io.github.warfolame.moveorder.persistence;

import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.domain.ReportSummary;
import io.github.warfolame.moveorder.domain.UpcomingMove;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read-only sums for the manager's report. Every number is one SQL aggregate over the same tables
 * the orders use: no second copy of the data, so the report cannot disagree with the orders.
 */
@Repository
public class ReportJdbc {

    private final JdbcTemplate jdbc;

    public ReportJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param today the first day of the upcoming list (an Almaty date)
     * @param days  how many days ahead the list goes
     */
    public ReportSummary summary(LocalDate today, int days) {
        Map<MoveOrderStatus, Long> byStatus = new EnumMap<>(MoveOrderStatus.class);
        for (MoveOrderStatus status : MoveOrderStatus.values()) {
            byStatus.put(status, 0L);
        }
        jdbc.query("SELECT status, count(*) AS n FROM move_order GROUP BY status",
                rs -> {
                    byStatus.put(MoveOrderJdbc.toStatus(rs.getString("status")), rs.getLong("n"));
                });

        long revenue = sum("SELECT coalesce(sum(price_kzt), 0) FROM move_order WHERE status = 'COMPLETED'");
        long pipeline = sum("""
                SELECT coalesce(sum(price_kzt), 0) FROM move_order
                WHERE status IN ('REQUESTED', 'SCHEDULED', 'IN_PROGRESS')
                """);
        long awaiting = sum("SELECT count(*) FROM move_order WHERE status = 'REQUESTED' AND NOT deposit_paid");
        long awaitingKzt = sum("""
                SELECT coalesce(sum(deposit_kzt), 0) FROM move_order
                WHERE status = 'REQUESTED' AND NOT deposit_paid
                """);

        List<UpcomingMove> upcoming = jdbc.query("""
                        SELECT b.move_date, c.name, o.business_key, o.status, o.rooms
                        FROM crew_booking b
                        JOIN crew c ON c.id = b.crew_id
                        JOIN move_order o ON o.id = b.move_order_id
                        WHERE b.move_date BETWEEN ? AND ? AND o.status IN ('SCHEDULED', 'IN_PROGRESS')
                        ORDER BY b.move_date, c.name
                        """,
                (rs, n) -> new UpcomingMove(
                        rs.getObject("move_date", LocalDate.class),
                        rs.getString("name"),
                        rs.getString("business_key"),
                        MoveOrderJdbc.toStatus(rs.getString("status")),
                        rs.getObject("rooms", Integer.class)),
                today, today.plusDays(days));

        return new ReportSummary(byStatus, revenue, pipeline, awaiting, awaitingKzt, upcoming);
    }

    private long sum(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
