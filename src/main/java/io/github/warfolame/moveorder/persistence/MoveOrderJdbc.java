package io.github.warfolame.moveorder.persistence;

import io.github.warfolame.moveorder.domain.Booking;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.DuplicateMoveOrder;
import io.github.warfolame.moveorder.domain.MoveDetails;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderCard;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderSearch;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.domain.Quote;
import io.github.warfolame.moveorder.domain.ResultPage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The {@code move_order} table (Flyway {@code V1}, {@code V2}), over plain JDBC.
 * Callers get domain types or a domain exception; they never see SQL, a
 * {@code Connection} or a {@code ResultSet}. Transactions are the caller's job.
 */
@Repository
public class MoveOrderJdbc {

    private static final String INSERT = """
            INSERT INTO move_order (id, business_key, status, title, deposit_paid)
            VALUES (?, ?, ?, ?, ?)
            """;

    private static final String COUNT = """
            SELECT count(*) FROM move_order WHERE business_key = ?
            """;

    private static final String FIND_BY_ID = """
            SELECT id, business_key, status, title, deposit_paid
            FROM move_order
            WHERE id = ?
            """;

    /** Locks the row until the transaction ends: two managers cannot complete the same order at once. */
    private static final String FIND_BY_ID_FOR_UPDATE = """
            SELECT id, business_key, status, title, deposit_paid
            FROM move_order
            WHERE id = ?
            FOR UPDATE
            """;

    private static final String UPDATE_STATUS = """
            UPDATE move_order SET status = ?, updated_at = now() WHERE id = ?
            """;

    private static final String INSERT_DETAILED = """
            INSERT INTO move_order (id, business_key, status, title, deposit_paid,
                                    customer_name, customer_phone, from_address, to_address,
                                    rooms, distance_km, floor, has_elevator, price_kzt, deposit_kzt)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String MARK_DEPOSIT_PAID = """
            UPDATE move_order SET deposit_paid = true, updated_at = now() WHERE id = ?
            """;

    private static final String CANCEL = """
            UPDATE move_order SET status = 'CANCELLED', cancel_reason = ?, updated_at = now() WHERE id = ?
            """;

    /** One order with its move, price and booking: the order card. */
    private static final String CARD = """
            SELECT o.id, o.business_key, o.status, o.title, o.deposit_paid,
                   o.customer_name, o.customer_phone, o.from_address, o.to_address,
                   o.rooms, o.distance_km, o.floor, o.has_elevator,
                   o.price_kzt, o.deposit_kzt, o.cancel_reason, o.created_at, o.updated_at,
                   b.crew_id, b.move_date, c.name AS crew_name
            FROM move_order o
            LEFT JOIN crew_booking b ON b.move_order_id = o.id
            LEFT JOIN crew c ON c.id = b.crew_id
            """;

    private static final String FIND_BY_NUMBER = """
            SELECT id, business_key, status, title, deposit_paid
            FROM move_order
            WHERE business_key = ?
            """;

    private final JdbcTemplate jdbc;

    public MoveOrderJdbc(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @throws DuplicateMoveOrder if an order with the same number is already stored
     */
    public void insert(MoveOrder order) {
        try {
            jdbc.update(INSERT,
                    order.id().value(),
                    order.number().value(),
                    toColumn(order.status()),
                    order.title(),
                    order.depositPaid());
        } catch (DuplicateKeyException e) {
            // the DataIntegrityViolationException for SQLState 23505 (unique violation).
            // Rethrown unchecked, so the caller's transaction rolls back.
            throw new DuplicateMoveOrder(order.number(), e);
        }
    }

    /** How many stored orders have this number: 0 or 1, because business_key is UNIQUE. */
    public int count(MoveOrderNumber number) {
        Integer n = jdbc.queryForObject(COUNT, Integer.class, number.value());
        return n == null ? 0 : n;
    }

    public Optional<MoveOrder> findById(MoveOrderId id) {
        return jdbc.query(FIND_BY_ID, MoveOrderJdbc::toOrder, id.value()).stream().findFirst();
    }

    /** Like {@link #findById}, and holds a row lock. Call it inside the caller's transaction. */
    public Optional<MoveOrder> findByIdForUpdate(MoveOrderId id) {
        return jdbc.query(FIND_BY_ID_FOR_UPDATE, MoveOrderJdbc::toOrder, id.value()).stream().findFirst();
    }

    /**
     * Writes the order's status. Only the status: the number, title and deposit do not change here.
     *
     * @throws IllegalStateException if no row has this id (the caller read it first, so this is a bug)
     */
    public void updateStatus(MoveOrder order) {
        expectOne(jdbc.update(UPDATE_STATUS, toColumn(order.status()), order.id().value()), order.id());
    }

    private static void expectOne(int rows, MoveOrderId id) {
        if (rows != 1) {
            throw new IllegalStateException("expected one move order row for " + id.value() + ", updated " + rows);
        }
    }

    /** {@code %}, {@code _} and the escape character itself match only themselves. */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static MoveOrderCard toCard(ResultSet rs, int rowNum) throws SQLException {
        MoveOrder order = toOrder(rs, rowNum);
        MoveDetails move = null;
        if (rs.getString("customer_name") != null) {
            move = new MoveDetails(
                    rs.getString("customer_name"),
                    rs.getString("customer_phone"),
                    rs.getString("from_address"),
                    rs.getString("to_address"),
                    rs.getInt("rooms"),
                    rs.getInt("distance_km"),
                    rs.getInt("floor"),
                    rs.getBoolean("has_elevator"));
        }
        Booking booking = null;
        UUID crew = rs.getObject("crew_id", UUID.class);
        if (crew != null) {
            booking = new Booking(new CrewId(crew), rs.getString("crew_name"), rs.getObject("move_date", LocalDate.class));
        }
        return new MoveOrderCard(
                order,
                move,
                rs.getObject("price_kzt", Long.class),
                rs.getObject("deposit_kzt", Long.class),
                booking,
                rs.getString("cancel_reason"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    /**
     * An order made through API v2: the order, what the move is, and its quoted price.
     *
     * @throws DuplicateMoveOrder if an order with the same number is already stored
     */
    public void insert(MoveOrder order, MoveDetails move, Quote quote) {
        try {
            jdbc.update(INSERT_DETAILED,
                    order.id().value(),
                    order.number().value(),
                    toColumn(order.status()),
                    order.title(),
                    order.depositPaid(),
                    move.customerName(),
                    move.customerPhone(),
                    move.fromAddress(),
                    move.toAddress(),
                    move.rooms(),
                    move.distanceKm(),
                    move.floor(),
                    move.elevator(),
                    quote.totalKzt(),
                    quote.depositKzt());
        } catch (DuplicateKeyException e) {
            throw new DuplicateMoveOrder(order.number(), e);
        }
    }

    /** Writes {@code deposit_paid = true}. The status does not change. */
    public void markDepositPaid(MoveOrder order) {
        expectOne(jdbc.update(MARK_DEPOSIT_PAID, order.id().value()), order.id());
    }

    /** Writes CANCELLED and the reason in one UPDATE: the CHECK wants both or neither. */
    public void cancel(MoveOrder order, String reason) {
        expectOne(jdbc.update(CANCEL, reason, order.id().value()), order.id());
    }

    public Optional<MoveOrderCard> findCard(MoveOrderId id) {
        return jdbc.query(CARD + " WHERE o.id = ?", MoveOrderJdbc::toCard, id.value()).stream().findFirst();
    }

    /**
     * One page of orders, newest first. The text matches part of the number, the title or the
     * customer's name, case ignored; {@code %} and {@code _} in it are plain characters.
     */
    public ResultPage<MoveOrderCard> search(MoveOrderSearch search) {
        StringBuilder where = new StringBuilder(" WHERE true");
        List<Object> args = new ArrayList<>();
        if (search.status() != null) {
            where.append(" AND o.status = ?");
            args.add(toColumn(search.status()));
        }
        if (search.text() != null) {
            where.append(" AND (o.business_key ILIKE ? OR o.title ILIKE ? OR o.customer_name ILIKE ?)");
            String like = "%" + escapeLike(search.text()) + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM move_order o" + where, Long.class, args.toArray());

        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(search.size());
        pageArgs.add((long) search.page() * search.size());
        List<MoveOrderCard> items = jdbc.query(
                CARD + where + " ORDER BY o.created_at DESC, o.id LIMIT ? OFFSET ?",
                MoveOrderJdbc::toCard, pageArgs.toArray());
        return new ResultPage<>(items, search.page(), search.size(), total == null ? 0 : total);
    }

    public Optional<MoveOrder> findByNumber(MoveOrderNumber number) {
        return jdbc.query(FIND_BY_NUMBER, MoveOrderJdbc::toOrder, number.value()).stream().findFirst();
    }

    private static MoveOrder toOrder(ResultSet rs, int rowNum) throws SQLException {
        return new MoveOrder(
                new MoveOrderId(rs.getObject("id", UUID.class)),
                new MoveOrderNumber(rs.getString("business_key")),
                rs.getString("title"),
                toStatus(rs.getString("status")),
                rs.getBoolean("deposit_paid"));
    }

    /** Domain status -> the text the CHECK constraint allows. */
    static String toColumn(MoveOrderStatus status) {
        return switch (status) {
            case REQUESTED -> "REQUESTED";
            case SCHEDULED -> "SCHEDULED";
            case IN_PROGRESS -> "IN_PROGRESS";
            case COMPLETED -> "COMPLETED";
            case CANCELLED -> "CANCELLED";
        };
    }

    /** Text from the table -> domain status. Unknown text is a bug, not a new status. */
    static MoveOrderStatus toStatus(String column) {
        return switch (column) {
            case "REQUESTED" -> MoveOrderStatus.REQUESTED;
            case "SCHEDULED" -> MoveOrderStatus.SCHEDULED;
            case "IN_PROGRESS" -> MoveOrderStatus.IN_PROGRESS;
            case "COMPLETED" -> MoveOrderStatus.COMPLETED;
            case "CANCELLED" -> MoveOrderStatus.CANCELLED;
            case null, default -> throw new IllegalStateException("unknown move order status in database: " + column);
        };
    }
}
