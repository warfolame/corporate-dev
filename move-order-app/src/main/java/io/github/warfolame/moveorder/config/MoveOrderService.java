package io.github.warfolame.moveorder.config;

import io.github.warfolame.moveorder.domain.Crew;
import io.github.warfolame.moveorder.domain.CrewBusy;
import io.github.warfolame.moveorder.domain.CrewId;
import io.github.warfolame.moveorder.domain.CrewNotFound;
import io.github.warfolame.moveorder.domain.CrewUnavailable;
import io.github.warfolame.moveorder.domain.DepositPayments;
import io.github.warfolame.moveorder.domain.DownstreamRejected;
import io.github.warfolame.moveorder.domain.DownstreamUnavailable;
import io.github.warfolame.moveorder.domain.DuplicateMoveOrder;
import io.github.warfolame.moveorder.domain.EventType;
import io.github.warfolame.moveorder.domain.InvalidInput;
import io.github.warfolame.moveorder.domain.MoveDetails;
import io.github.warfolame.moveorder.domain.MoveOrder;
import io.github.warfolame.moveorder.domain.MoveOrderCard;
import io.github.warfolame.moveorder.domain.MoveOrderChanged;
import io.github.warfolame.moveorder.domain.MoveOrderEvent;
import io.github.warfolame.moveorder.domain.MoveOrderId;
import io.github.warfolame.moveorder.domain.MoveOrderNotFound;
import io.github.warfolame.moveorder.domain.MoveOrderNumber;
import io.github.warfolame.moveorder.domain.MoveOrderRule;
import io.github.warfolame.moveorder.domain.MoveOrderSearch;
import io.github.warfolame.moveorder.domain.MoveOrderStatus;
import io.github.warfolame.moveorder.domain.PriceCalculator;
import io.github.warfolame.moveorder.domain.Quote;
import io.github.warfolame.moveorder.domain.ResultPage;
import io.github.warfolame.moveorder.domain.TransitionNotAllowed;
import io.github.warfolame.moveorder.handler.CorrelationFilter;
import io.github.warfolame.moveorder.persistence.CrewJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderEntity;
import io.github.warfolame.moveorder.persistence.MoveOrderEventJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderJdbc;
import io.github.warfolame.moveorder.persistence.MoveOrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers move orders and walks them through their life: deposit, crew and day, start, complete,
 * or cancel. All status rules come in through {@link MoveOrderRule}; storage goes through the JDBC
 * classes; the payment provider through the port {@link DepositPayments}. Who may call
 * {@link #complete} is checked here too, not only on the URL.
 *
 * <p>Every change follows the same steps, inside one transaction:
 * <ol>
 *   <li>read the row {@code FOR UPDATE}, so two people cannot change the same order at once;</li>
 *   <li>ask the rules; a refusal is {@link TransitionNotAllowed} (409) and nothing is written;</li>
 *   <li>write the change, and one line of history ({@link MoveOrderEvent}) with who and which request;</li>
 *   <li>for what the customer must hear about, publish {@link MoveOrderChanged}: the SMS goes out only
 *       after the commit ({@link CustomerNotifier}), so a rolled-back change never sends one.</li>
 * </ol>
 */
@Service
public class MoveOrderService {

    private static final Logger log = LoggerFactory.getLogger(MoveOrderService.class);

    /** The actor of a change made by the application itself, not by a logged-in person. */
    static final String SYSTEM = "system";

    private final MoveOrderRule rules;
    private final MoveOrderJdbc orders;
    private final MoveOrderRepository rows;
    private final DepositPayments payments;
    private final CrewJdbc crews;
    private final MoveOrderEventJdbc history;
    private final PriceCalculator prices;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;
    private final MeterRegistry meters;

    public MoveOrderService(MoveOrderRule rules, MoveOrderJdbc orders, MoveOrderRepository rows,
                            DepositPayments payments, CrewJdbc crews, MoveOrderEventJdbc history,
                            PriceCalculator prices, ApplicationEventPublisher publisher, Clock clock,
                            MeterRegistry meters) {
        this.rules = rules;
        this.orders = orders;
        this.rows = rows;
        this.payments = payments;
        this.crews = crews;
        this.history = history;
        this.prices = prices;
        this.publisher = publisher;
        this.clock = clock;
        this.meters = meters;
    }

    /**
     * @return the order in status {@code to}
     * @throws IllegalStateException if any rule forbids the change
     */
    public MoveOrder move(MoveOrder order, MoveOrderStatus to) {
        rules.check(order, to);
        return order.withStatus(to);
    }

    /**
     * Reads one stored order. Changes nothing.
     *
     * @throws MoveOrderNotFound if no order has this id
     */
    public MoveOrder get(MoveOrderId id) {
        return orders.findById(id).orElseThrow(() -> new MoveOrderNotFound(id));
    }

    /**
     * The locked action: the move is done, the customer is billed and the crew is paid. Only a
     * manager may do it. {@code @PreAuthorize} is the second lock behind the URL rule in
     * {@link SecurityConfig}, with the same role: for a dispatcher this method never starts,
     * so no row is read and none changes. The domain rules still decide whether the move is allowed.
     *
     * <p>Lab 6: settling with the payment provider is <b>required</b> for COMPLETED, and it happens
     * <b>before</b> the status is written. A COMPLETED order is billed and cannot be reopened (Lab 1),
     * so it must never be COMPLETED while the money is not settled. In order, inside one transaction
     * that holds the row lock:
     * <ol>
     *   <li>already COMPLETED: return it as it is. No second settlement, so a retry is safe.</li>
     *   <li>the rules refuse (not IN_PROGRESS): {@link TransitionNotAllowed}. The provider is not called.</li>
     *   <li>{@code payments.settle} once. If it throws, nothing has been written: the row stays IN_PROGRESS.</li>
     *   <li>write COMPLETED and log who did it.</li>
     * </ol>
     *
     * @param actor who completes it: {@code Authentication.getName()}, the token's {@code sub},
     *              never a name from the request body
     * @return the order in status COMPLETED
     * @throws MoveOrderNotFound      if no order has this id
     * @throws TransitionNotAllowed   if the status table forbids it (only IN_PROGRESS may complete); nothing is written
     * @throws DownstreamUnavailable  the provider timed out or answered 429 / 5xx; nothing is written
     * @throws DownstreamRejected     the provider refused (4xx); nothing is written
     */
    @Transactional
    @PreAuthorize("hasRole('" + Roles.MANAGER + "')")
    public MoveOrder complete(MoveOrderId id, String actor) {
        Objects.requireNonNull(actor, "actor must not be null");
        MoveOrder order = orders.findByIdForUpdate(id).orElseThrow(() -> new MoveOrderNotFound(id));
        if (order.status() == MoveOrderStatus.COMPLETED) {
            log.info("move order {} ({}) already COMPLETED, asked again by {}: not settled twice",
                    order.number().value(), id.value(), actor);
            return order;
        }
        MoveOrder completed = move(order, MoveOrderStatus.COMPLETED);
        try {
            payments.settle(order.number());
        } catch (DownstreamUnavailable | DownstreamRejected e) {
            log.info("move order {} ({}) stays {}: settlement failed, {}",
                    order.number().value(), id.value(), order.status(), e.getMessage());
            throw e;
        }
        orders.updateStatus(completed);
        record(completed, EventType.COMPLETED, actor, "settled with the payment provider");
        publisher.publishEvent(new MoveOrderChanged(completed.number(), EventType.COMPLETED));
        log.info("move order {} ({}) {} -> {} by {}",
                order.number().value(), id.value(), order.status(), completed.status(), actor);
        return completed;
    }

    /**
     * Stores a new order in status REQUESTED. One transaction per call: once this
     * returns, the order is committed.
     *
     * @throws DuplicateMoveOrder if an order with this number already exists; that order stays
     */
    @Transactional
    public MoveOrder register(MoveOrderId id, MoveOrderNumber number, String title) {
        return register(id, number, title, SYSTEM);
    }

    /**
     * API v1: a new order with a number and a title only, by {@code actor}.
     *
     * @throws DuplicateMoveOrder if an order with this number already exists; that order stays
     */
    @Transactional
    public MoveOrder register(MoveOrderId id, MoveOrderNumber number, String title, String actor) {
        MoveOrder order = MoveOrder.requested(id, number, title);
        MoveOrder stored = persist(MoveOrderEntity.of(order));
        record(stored, EventType.CREATED, actor, null);
        return stored;
    }

    /**
     * API v2: a new order with the whole move. The price is quoted here, from the same
     * {@link PriceCalculator} as {@link #quote}, and stored with the order: a later tariff change does
     * not change what this customer was promised.
     *
     * @param title {@code null} or blank for the default, e.g. {@code 3-room: Abay 10 -> Dostyk 5}
     * @throws DuplicateMoveOrder if an order with this number already exists; that order stays
     */
    @Transactional
    public MoveOrderCard register(MoveOrderId id, MoveOrderNumber number, String title, MoveDetails move, String actor) {
        Quote quote = prices.quote(move);
        String name = title == null || title.isBlank() ? move.defaultTitle() : title.strip();
        MoveOrder order = MoveOrder.requested(id, number, name);
        persist(MoveOrderEntity.of(order, move, quote));
        record(order, EventType.CREATED, actor, "quoted " + quote.totalKzt() + " KZT");
        log.info("move order {} ({}) registered by {}, quoted {} KZT", number.value(), id.value(), actor, quote.totalKzt());
        return card(id);
    }

    /** What a move would cost. Changes nothing. */
    public Quote quote(int rooms, int distanceKm, int floor, boolean elevator) {
        return prices.quote(rooms, distanceKm, floor, elevator);
    }

    /** @throws MoveOrderNotFound if no order has this id */
    public MoveOrderCard card(MoveOrderId id) {
        return orders.findCard(id).orElseThrow(() -> new MoveOrderNotFound(id));
    }

    public ResultPage<MoveOrderCard> search(MoveOrderSearch search) {
        return orders.search(search);
    }

    /**
     * Oldest first.
     *
     * @throws MoveOrderNotFound if no order has this id
     */
    public List<MoveOrderEvent> history(MoveOrderId id) {
        card(id);
        return history.history(id);
    }

    /**
     * The customer paid the deposit. Only a REQUESTED order takes one; paying twice changes nothing
     * and writes no second line (a double click is safe).
     *
     * @throws TransitionNotAllowed if the order is past REQUESTED and has no deposit
     */
    @Transactional
    public MoveOrderCard recordDeposit(MoveOrderId id, String actor) {
        MoveOrder order = lock(id);
        if (order.depositPaid()) {
            return card(id);
        }
        if (order.status() != MoveOrderStatus.REQUESTED) {
            throw new TransitionNotAllowed("Move order " + order.number().value()
                    + " is " + order.status() + ": a deposit is taken only on a REQUESTED order");
        }
        MoveOrder paid = order.payDeposit();
        orders.markDepositPaid(paid);
        MoveOrderCard card = card(id);
        record(paid, EventType.DEPOSIT_PAID, actor,
                card.depositKzt() == null ? null : "deposit " + card.depositKzt() + " KZT");
        log.info("move order {} ({}) deposit paid, recorded by {}", order.number().value(), id.value(), actor);
        return card;
    }

    /**
     * Books a crew for a day: REQUESTED -> SCHEDULED. In order: the date is today or later (Almaty);
     * the status table and the deposit rule allow SCHEDULED; the crew is active and big enough; then
     * the booking row, whose UNIQUE (crew, day) decides a race between two dispatchers.
     *
     * @throws InvalidInput         the day is in the past
     * @throws CrewNotFound         no such crew
     * @throws TransitionNotAllowed not REQUESTED, or the deposit is not paid
     * @throws CrewUnavailable      the crew is inactive or too small for the rooms
     * @throws CrewBusy             the crew already has a move that day
     */
    @Transactional
    public MoveOrderCard schedule(MoveOrderId id, CrewId crewId, LocalDate day, String actor) {
        Objects.requireNonNull(day, "day must not be null");
        if (day.isBefore(today())) {
            throw new InvalidInput("moveDate must be today or later, today is " + today());
        }
        MoveOrder order = lock(id);
        Crew crew = crews.findById(crewId).orElseThrow(() -> new CrewNotFound(crewId));
        MoveOrder scheduled = move(order, MoveOrderStatus.SCHEDULED);
        MoveDetails move = card(id).details();
        // an API v1 order has no rooms: only "is the crew active" applies to it
        crew.checkCanTake(move == null ? 1 : move.rooms());
        crews.book(id, crew, day);
        orders.updateStatus(scheduled);
        record(scheduled, EventType.SCHEDULED, actor, "crew " + crew.name() + " on " + day);
        publisher.publishEvent(new MoveOrderChanged(order.number(), EventType.SCHEDULED));
        log.info("move order {} ({}) {} -> {} by {}: crew {} on {}",
                order.number().value(), id.value(), order.status(), scheduled.status(), actor, crew.name(), day);
        return card(id);
    }

    /**
     * The crew is at the door: SCHEDULED -> IN_PROGRESS, not before the booked day.
     *
     * @throws TransitionNotAllowed not SCHEDULED, or the move day is still ahead
     */
    @Transactional
    public MoveOrderCard start(MoveOrderId id, String actor) {
        MoveOrder order = lock(id);
        MoveOrder started = move(order, MoveOrderStatus.IN_PROGRESS);
        MoveOrderCard card = card(id);
        if (card.booking() != null && card.booking().moveDate().isAfter(today())) {
            throw new TransitionNotAllowed("Move order " + order.number().value() + " is booked for "
                    + card.booking().moveDate() + ": it cannot start before that day");
        }
        orders.updateStatus(started);
        record(started, EventType.STARTED, actor, null);
        log.info("move order {} ({}) {} -> {} by {}",
                order.number().value(), id.value(), order.status(), started.status(), actor);
        return card(id);
    }

    /**
     * The customer called it off: REQUESTED or SCHEDULED -> CANCELLED, with a reason. The crew's day
     * is freed. Cancelling a cancelled order changes nothing. A started or completed move cannot be
     * cancelled (409).
     *
     * @param reason why, for people; it goes into the history, not into the log
     * @throws TransitionNotAllowed IN_PROGRESS or COMPLETED
     */
    @Transactional
    public MoveOrderCard cancel(MoveOrderId id, String reason, String actor) {
        if (reason == null || reason.isBlank()) {
            throw new InvalidInput("reason must not be blank");
        }
        MoveOrder order = lock(id);
        if (order.status() == MoveOrderStatus.CANCELLED) {
            return card(id);
        }
        MoveOrder cancelled = move(order, MoveOrderStatus.CANCELLED);
        crews.release(id);
        orders.cancel(cancelled, reason.strip());
        record(cancelled, EventType.CANCELLED, actor, reason.strip());
        publisher.publishEvent(new MoveOrderChanged(order.number(), EventType.CANCELLED));
        log.info("move order {} ({}) {} -> {} by {}{}",
                order.number().value(), id.value(), order.status(), cancelled.status(), actor,
                order.depositPaid() ? ": deposit to refund" : "");
        return card(id);
    }

    /** Today in Almaty ({@code app.time-zone}), whatever the server's zone is. */
    LocalDate today() {
        return LocalDate.now(clock);
    }

    private MoveOrder lock(MoveOrderId id) {
        return orders.findByIdForUpdate(id).orElseThrow(() -> new MoveOrderNotFound(id));
    }

    /** One history line in this transaction, and one tick of {@code move_orders.events{type=...}}. */
    private void record(MoveOrder order, EventType type, String actor, String note) {
        history.append(MoveOrderEvent.of(order, type, actor, note, MDC.get(CorrelationFilter.MDC_KEY)));
        meters.counter("move_orders.events", "type", type.name()).increment();
    }

    /**
     * Proves atomicity: two INSERTs with the same number in one transaction.
     * The second one fails, {@link DuplicateMoveOrder} leaves this method,
     * and the first INSERT is rolled back with it, so nothing is stored.
     *
     * @throws DuplicateMoveOrder always, from the second INSERT
     */
    @Transactional
    public void insertTwice(MoveOrderNumber number) {
        persist(MoveOrderEntity.of(MoveOrder.requested(MoveOrderId.newId(), number, "2-room flat: Abay 10 -> Dostyk 5")));
        persist(MoveOrderEntity.of(MoveOrder.requested(MoveOrderId.newId(), number, "Same flat, sent again")));
    }

    /** How many stored orders have this number: 0 or 1, counted through JPA. */
    @Transactional(readOnly = true)
    public long count(MoveOrderNumber number) {
        return rows.countByBusinessKey(number.value());
    }

    /**
     * One INSERT through JPA, flushed now: the history row written next (plain SQL, same transaction)
     * needs the order row to exist, and a duplicate number must fail here, not at commit.
     *
     * @throws DuplicateMoveOrder if the number is taken; the caller's transaction rolls back
     */
    private MoveOrder persist(MoveOrderEntity row) {
        try {
            return rows.saveAndFlush(row).toDomain();
        } catch (DataIntegrityViolationException e) {
            if (isUniqueViolation(e)) {
                throw new DuplicateMoveOrder(row.toDomain().number(), e);
            }
            throw e;
        }
    }

    /** SQLState 23505: unique_violation. Any other broken constraint is a bug and stays one. */
    private static boolean isUniqueViolation(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
